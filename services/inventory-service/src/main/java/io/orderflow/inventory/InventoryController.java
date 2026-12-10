package io.orderflow.inventory;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
@RestController @RequestMapping("/inventory")
public class InventoryController {
    private final InventoryService service;
    public InventoryController(InventoryService service){this.service=service;}
    @GetMapping Object list(){return service.list();}
    @GetMapping("/stock/{sku}") Object get(@PathVariable String sku){return service.get(sku);}
    @GetMapping("/catalog/{sku}") Object catalog(@PathVariable String sku){return service.catalog(sku);}
    @GetMapping("/reservations/{id}") Object reservation(@PathVariable UUID id,Authentication auth){
        if(auth.getAuthorities().stream().noneMatch(a->a.getAuthority().equals("ROLE_OPS")))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operations only");
        return service.reservation(id);
    }
}
