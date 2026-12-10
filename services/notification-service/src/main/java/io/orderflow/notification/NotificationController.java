package io.orderflow.notification;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service){this.service=service;}
    @GetMapping("/{orderId}") Object list(@PathVariable UUID orderId){return service.list(orderId);}
}
