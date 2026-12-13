package org.fream.plugin;

import java.nio.file.Path;

/**
 * A plugin jar with only a client part, type=client: no server code, its descriptor is its manifest
 */
final class ClientOnlyPlugin implements FreamPlugin {

    private final PluginDescriptor descriptor;
    private final Path jar;

    ClientOnlyPlugin(PluginManifest manifest, Path jar) {
        this.descriptor = manifest.toDescriptorBuilder()
                .clientBundle(org.fream.plugin.client.ClientManifest.FILE, manifest.clientRequired()).build();
        this.jar = jar;
    }

    @Override
    public PluginDescriptor descriptor() {
        return descriptor;
    }

    /**
     * Jar the client part comes from
     * @return Path of the jar
     */
    Path jar() {
        return jar;
    }

    /**
     * Pseudo class name in the plugin's package, the package rule holds, no code exists
     */
    String className() {
        return PluginChecks.packageOf(descriptor.id()) + ".ClientOnlyPlugin";
    }
}
