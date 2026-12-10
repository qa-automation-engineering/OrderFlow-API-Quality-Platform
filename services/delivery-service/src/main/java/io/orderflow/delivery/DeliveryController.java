package io.orderflow.delivery;

import io.orderflow.domain.Delivery;
import io.orderflow.runtime.QueryPage;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/deliveries")
public class DeliveryController {
    private final DeliveryService service;
    private final DeliveryQueries queries;
    public DeliveryController(DeliveryService service,DeliveryQueries queries){this.service=service;this.queries=queries;}
    @GetMapping("/{id}") Object get(@PathVariable UUID id){return service.get(id);}
    @GetMapping("/{id}/history") Object history(@PathVariable UUID id){return service.history(id);}
    @PostMapping("/{id}/ship") Object ship(@PathVariable UUID id){return service.ship(id);}
    @PostMapping("/{id}/deliver") Object deliver(@PathVariable UUID id){return service.deliver(id);}
    @GetMapping Object queue(@RequestParam Delivery status,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        return queries.queue(status,new QueryPage(limit,offset));
    }
    @GetMapping("/summary") Object summary(){return queries.summary();}
}
