package org.fream.sandbox;

import org.fream.permission.CorePermissions;
import org.fream.plugin.RequiresPermission;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the sandbox can do on this server, checked anew on every call, for the settings page
 */
@RestController
public class SandboxController {

    private final SandboxInterface sandbox;

    public SandboxController(SandboxInterface sandbox) {
        this.sandbox = sandbox;
    }

    /**
     * Sandbox state, checked again
     * @return Status
     */
    @GetMapping("/api/admin/sandbox")
    @PreAuthorize("isAuthenticated()")
    @RequiresPermission(CorePermissions.ADMIN_SETTINGS)
    public SandboxInterface.Status status() {
        return sandbox.status(true);
    }
}
