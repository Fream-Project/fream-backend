package org.fream.plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a plugin is and needs, checked by the server on start
 * Plugin not meeting its requirements stays off, reason shown in the plugin menu
 * @param id: String unique [a-z0-9][a-z0-9-]{1,39}, code in org.fream.plugins.<id with _>, endpoints under
 * /api/plugins/<id>/
 * @param name: String display name
 * @param version: String semantic version of the plugin
 * @param author: String who made it
 * @param description: String what it does
 * @param requiredApi: String VersionRange of plugin API versions, see PluginApi VERSION
 * @param requiredBackend: String backend versions it works with
 * @param requiredClient: String client versions its client part needs, empty for any or no client part
 * @param dependencies: List of other plugins
 * @param permissions: List of its rights besides the automatic plugin.<id>.use
 * @param limits: List of its limits per user set by roles, named plugin.<id>.<name>
 * @param clientBundle: String entry file of the client part relative to fream-client/, served under
 * /api/plugins/<id>/client/, null if none
 * @param clientRequired: boolean plugin does not work without its client part, users must confirm it
 * @param configPage: String configuration page relative to fream-admin/, shown behind the gear icon, null if none
 * @param adminPages: List of pages with own entry in the admin navigation
 */
public record PluginDescriptor(
        String id,
        String name,
        String version,
        String author,
        String description,
        String requiredApi,
        String requiredBackend,
        String requiredClient,
        List<PluginDependency> dependencies,
        List<PermissionDefinition> permissions,
        List<LimitDefinition> limits,
        String clientBundle,
        boolean clientRequired,
        String configPage,
        List<AdminPage> adminPages
) {

    /**
     * Copies the lists, null becomes empty
     */
    public PluginDescriptor {
        // copied, not cleaned, a null entry is a plugin mistake the server reports
        dependencies = dependencies == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(dependencies));
        permissions = permissions == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(permissions));
        limits = limits == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(limits));
        adminPages = adminPages == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(adminPages));
    }

    /**
     * Starts a descriptor with the required fields, the rest is optional
     * @param id: String plugin id
     * @param name: String display name
     * @param version: String semantic version
     * @return Builder for the rest
     */
    public static Builder builder(String id, String name, String version) {
        return new Builder(id, name, version);
    }

    /**
     * Builder for the optional fields, setters return the builder
     */
    public static final class Builder {
        private final String id;
        private final String name;
        private final String version;
        private String author = "";
        private String description = "";
        private String requiredApi = "";
        private String requiredBackend = "";
        private String requiredClient = "";
        private List<PluginDependency> dependencies = List.of();
        private List<PermissionDefinition> permissions = List.of();
        private List<LimitDefinition> limits = List.of();
        private String clientBundle;
        private boolean clientRequired;
        private String configPage;
        private List<AdminPage> adminPages = List.of();

        private Builder(String id, String name, String version) {
            this.id = id;
            this.name = name;
            this.version = version;
        }

        public Builder author(String author) { this.author = author; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Builder requiredApi(String range) { this.requiredApi = range; return this; }
        public Builder requiredBackend(String range) { this.requiredBackend = range; return this; }
        public Builder requiredClient(String range) { this.requiredClient = range; return this; }
        public Builder dependencies(PluginDependency... dependencies) { this.dependencies = java.util.Arrays.asList(dependencies); return this; }
        public Builder permissions(PermissionDefinition... permissions) { this.permissions = java.util.Arrays.asList(permissions); return this; }
        public Builder limits(LimitDefinition... limits) { this.limits = java.util.Arrays.asList(limits); return this; }
        /**
         * Client part of the plugin
         * @param path: String entry file relative to fream-client/
         * @param required: boolean plugin does not work without it
         * @return Builder
         */
        public Builder clientBundle(String path, boolean required) { this.clientBundle = path; this.clientRequired = required; return this; }
        public Builder configPage(String path) { this.configPage = path; return this; }
        public Builder adminPages(AdminPage... pages) { this.adminPages = java.util.Arrays.asList(pages); return this; }

        /**
         * Builds the descriptor
         * @return PluginDescriptor
         */
        public PluginDescriptor build() {
            return new PluginDescriptor(id, name, version, author, description, requiredApi, requiredBackend,
                    requiredClient, dependencies, permissions, limits, clientBundle, clientRequired, configPage, adminPages);
        }
    }
}
