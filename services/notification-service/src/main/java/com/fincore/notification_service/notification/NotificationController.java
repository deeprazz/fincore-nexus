package com.fincore.notification_service.notification;

import com.fincore.notification_service.email.EmailDispatchService;
import com.fincore.notification_service.email.EmailLogResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final EmailDispatchService emailDispatchService;

    public NotificationController(
            NotificationService notificationService,
            EmailDispatchService emailDispatchService
    ) {
        this.notificationService = notificationService;
        this.emailDispatchService = emailDispatchService;
    }

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> listAll(
            @RequestParam(required = false) UUID customerId) {
        return ResponseEntity.ok(notificationService.getNotifications(customerId));
    }

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<NotificationResponse>> listForCustomer(
            @PathVariable UUID customerId) {
        return ResponseEntity.ok(notificationService.getNotifications(customerId));
    }

    @GetMapping("/email-logs")
    public ResponseEntity<List<EmailLogResponse>> listEmailLogs(
            @RequestParam(required = false) UUID customerId) {
        return ResponseEntity.ok(emailDispatchService.getEmailLogs(customerId));
    }
}
