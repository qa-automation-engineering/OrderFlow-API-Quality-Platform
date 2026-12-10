package io.orderflow.order;

import io.orderflow.domain.OrderRequest;
import io.orderflow.domain.OrderSaga.Status;
import io.orderflow.runtime.QueryPage;
import java.security.Principal;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/orders")
public class OrderController {
    record Request(String sku,int quantity,long unitPrice) {}
    private final OrderService service;
    private final InventoryQueryClient inventory;
    private final OrderQueries queries;
    public OrderController(OrderService service,InventoryQueryClient inventory,OrderQueries queries){
        this.service=service;this.inventory=inventory;this.queries=queries;
    }
    @GetMapping("/availability/{sku}") InventoryQueryClient.Availability availability(@PathVariable String sku){return inventory.get(sku);}
    @PostMapping ResponseEntity<OrderService.Order> create(@RequestBody Request body,@RequestHeader("Idempotency-Key") String key,Principal principal,HttpServletRequest request){
        var result=service.create(new OrderRequest(principal.getName(),body.sku,body.quantity,body.unitPrice),key,(UUID)request.getAttribute("correlationId"));
        return ResponseEntity.status(result.created()?201:200).body(result.order());
    }
    @GetMapping("/{id}") OrderService.Order get(@PathVariable UUID id,Principal p){return service.get(id,p.getName());}
    @GetMapping java.util.List<OrderService.Order> list(@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset,Principal p){return service.list(p.getName(),limit,offset);}
    @GetMapping("/{id}/history") Object history(@PathVariable UUID id,Principal p){return service.history(id,p.getName());}
    @PostMapping("/{id}/cancel") ResponseEntity<OrderService.Order> cancel(@PathVariable UUID id,Principal p){return ResponseEntity.accepted().body(service.cancel(id,p.getName()));}
    @GetMapping("/search") Object search(@RequestParam Status status,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset,Principal p){
        return queries.search(p.getName(),status,new QueryPage(limit,offset));
    }
    @GetMapping("/summary") Object summary(Principal p){return queries.summary(p.getName());}
    @PostMapping("/quote") OrderQueries.Quote quote(@RequestBody Request body,Principal p){return queries.quote(new OrderRequest(p.getName(),body.sku,body.quantity,body.unitPrice));}
}
