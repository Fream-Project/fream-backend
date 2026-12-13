package org.fream.system;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public information about this backend, no login needed: clients and plugins check the version before they use it
 */
@RestController
@RequestMapping("/api/info")
public class InfoController {

    private final BackendVersion backendVersion;

    public InfoController(BackendVersion backendVersion) {
        this.backendVersion = backendVersion;
    }

    /**
     * Name and versions of the server
     * @return Map name, version and plugin API version
     */
    @GetMapping
    public Map<String, String> info() {
        return Map.of("name", "Fream", "version", backendVersion.text(), "pluginApiVersion",
                org.fream.plugin.PluginApi.VERSION);
    }
}
