package org.fream.system;

import org.fream.FreamApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Restart of the backend from the admin UI, e.g. after installing plugins
 */
@RestController
public class RestartController {

    /**
     * Restarts the server
     * @return ResponseEntity ok, 409 if not possible
     */
    @PostMapping("/api/admin/system/restart")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RESTART)
    public ResponseEntity<?> restart() {
        if (!FreamApplication.restart(500)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "RESTART_NOT_POSSIBLE",
                    "message", "A restart is already running, or the backend was not started through its main class"));
        }
        return ResponseEntity.accepted().body(Map.of("restarting", true));
    }
}
