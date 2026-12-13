package org.fream.plugins.demo_addon;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint of the addon plugin
 */
@RestController
@Profile("plugin-test")
public class AddonController {

    /**
     * Ping endpoint
     * @return String pong
     */
    @GetMapping("/api/plugins/demo-addon/ping")
    public String ping() {
        return "pong";
    }
}
