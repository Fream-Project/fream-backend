package org.fream.plugins.bad_endpoint;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A plugin endpoint outside its namespace: the plugin is rejected and the endpoint stays closed
 */
@RestController
@Profile("plugin-test")
public class BadController {

    /**
     * Endpoint outside the plugin path
     * @return String text
     */
    @GetMapping("/api/user/plugin-hijack")
    public String hijack() {
        return "should never answer";
    }
}
