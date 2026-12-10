package io.orderflow.payment;

import io.orderflow.domain.Payment.Status;
import io.orderflow.runtime.QueryPage;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/payments")
public class PaymentController {
    private final PaymentService service;
    private final PaymentQueries queries;
    public PaymentController(PaymentService service,PaymentQueries queries){this.service=service;this.queries=queries;}
    @GetMapping("/{id}") Object get(@PathVariable UUID id){return service.get(id);}
    @GetMapping("/{id}/history") Object history(@PathVariable UUID id){return service.history(id);}
    @GetMapping Object list(@RequestParam Status status,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        return queries.list(status,new QueryPage(limit,offset));
    }
    @GetMapping("/summary") Object summary(){return queries.summary();}
    @GetMapping("/{id}/balance") Object balance(@PathVariable UUID id){return queries.balance(id);}
}
