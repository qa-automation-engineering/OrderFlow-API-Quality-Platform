package io.orderflow.delivery;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/deliveries")
public class DeliveryController {
    private final DeliveryService service;
    public DeliveryController(DeliveryService service){this.service=service;}
    @GetMapping("/{id}") Object get(@PathVariable UUID id){return service.get(id);}
    @GetMapping("/{id}/history") Object history(@PathVariable UUID id){return service.history(id);}
    @PostMapping("/{id}/ship") Object ship(@PathVariable UUID id){return service.ship(id);}
    @PostMapping("/{id}/deliver") Object deliver(@PathVariable UUID id){return service.deliver(id);}
}
