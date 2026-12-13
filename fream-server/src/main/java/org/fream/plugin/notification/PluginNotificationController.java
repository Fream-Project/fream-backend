package org.fream.plugin.notification;

import org.fream.plugin.CurrentUserAccess;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Notifications of plugins for the calling user: the client shows the pending ones and confirms each
 */
@RestController
public class PluginNotificationController {

    private final PluginNotificationService notifications;
    private final CurrentUserAccess currentUser;

    public PluginNotificationController(PluginNotificationService notifications, CurrentUserAccess currentUser) {
        this.notifications = notifications;
        this.currentUser = currentUser;
    }

    /**
     * Open notifications of the own user
     * @return ResponseEntity list, 401 without login
     */
    @GetMapping("/api/notifications")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> pending() {
        return currentUser.currentUserId()
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(notifications.pending(user)))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    /**
     * Confirms that a client has shown it, it is deleted. 404 if it is not one of the user's
     */
    @DeleteMapping("/api/notifications/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> confirm(@PathVariable UUID id) {
        UUID user = currentUser.currentUserId().orElse(null);
        if (user == null) {
            return ResponseEntity.status(401).build();
        }
        return notifications.confirm(user, id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
