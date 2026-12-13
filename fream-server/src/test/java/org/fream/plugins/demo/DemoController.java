package org.fream.plugins.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint of the demo test plugin
 */
@RestController
@Profile("plugin-test")
public class DemoController {

    /**
     * Demo endpoint
     * @return String greeting
     */
    @GetMapping("/api/plugins/demo/hello")
    public String hello() {
        return "hello from demo";
    }
}
