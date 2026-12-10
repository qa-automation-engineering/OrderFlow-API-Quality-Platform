package io.orderflow.runtime;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Operations on existing recovery records only. The gateway exposes fixed local service routes. */
@RestController
@RequestMapping("/internal/recovery")
public class RecoveryController {
    private final DeadLetterStore store;

    public RecoveryController(DeadLetterStore store) {
        this.store = store;
    }

    @GetMapping
    public List<DeadLetterStore.View> list(@RequestParam UUID orderId,
                                           @RequestParam(defaultValue = "20") int limit,
                                           @RequestParam(defaultValue = "0") int offset) {
        return store.list(orderId, new QueryPage(limit, offset));
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DeadLetterStore.View retry(@PathVariable long id) {
        return store.requeue(id);
    }
}
