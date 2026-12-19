package com.royaume.backend.Controller;

import com.royaume.backend.Service.AdminNotificationService;
import com.royaume.backend.Service.AdminNotificationService.Feed;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/admin/notifications")
public class AdminNotificationController {
    private final AdminNotificationService notifications;

    public AdminNotificationController(AdminNotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public Feed feed(Principal admin) {
        return notifications.feed(admin.getName());
    }

    @PutMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(Principal admin, @RequestParam(required = false) Long id) {
        notifications.markRead(admin.getName(), id);
    }
}
