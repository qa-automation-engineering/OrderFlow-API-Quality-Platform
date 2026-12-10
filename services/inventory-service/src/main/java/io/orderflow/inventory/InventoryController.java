package io.orderflow.inventory;

import io.orderflow.runtime.QueryPage;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController @RequestMapping("/inventory")
public class InventoryController {
    private final InventoryService service;
    private final InventoryQueries queries;
    public InventoryController(InventoryService service,InventoryQueries queries){this.service=service;this.queries=queries;}
    @GetMapping Object list(){return service.list();}
    @GetMapping("/stock/{sku}") Object get(@PathVariable String sku){return service.get(sku);}
    @GetMapping("/catalog/{sku}") Object catalog(@PathVariable String sku){return service.catalog(sku);}
    private static void requireOps(Authentication auth){
        if(auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_OPS")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operations only");
    }
    @GetMapping("/reservations/{id}") Object reservation(@PathVariable UUID id,Authentication auth){
        requireOps(auth);return service.reservation(id);
    }
    @GetMapping("/catalog") Object catalogList(@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        return queries.catalog(new QueryPage(limit,offset));
    }
    @GetMapping("/available") Object available(@RequestParam(defaultValue="1") int minimum,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        return queries.available(minimum,new QueryPage(limit,offset));
    }
    @GetMapping("/summary") Object summary(){return queries.summary();}
    @GetMapping("/reservations") Object reservations(@RequestParam String sku,@RequestParam String status,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset,Authentication auth){
        requireOps(auth);return queries.reservations(sku,status,new QueryPage(limit,offset));
    }
}
