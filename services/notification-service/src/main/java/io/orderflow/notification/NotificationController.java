package io.orderflow.notification;

import io.orderflow.runtime.QueryPage;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService service;
    private final NotificationQueries queries;
    public NotificationController(NotificationService service,NotificationQueries queries){this.service=service;this.queries=queries;}
    @GetMapping("/{orderId}") Object list(@PathVariable UUID orderId){return service.list(orderId);}
    @GetMapping Object search(@RequestParam String type,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        return queries.search(type,new QueryPage(limit,offset));
    }
    @GetMapping("/summary") Object summary(){return queries.summary();}
}
