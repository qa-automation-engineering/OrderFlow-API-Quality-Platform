package io.orderflow.payment;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/payments")
public class PaymentController {
    private final PaymentService service;
    public PaymentController(PaymentService service){this.service=service;}
    @GetMapping("/{id}") Object get(@PathVariable UUID id){return service.get(id);}
    @GetMapping("/{id}/history") Object history(@PathVariable UUID id){return service.history(id);}
}
