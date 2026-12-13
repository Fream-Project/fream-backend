package org.fream.plugin.launch;

import org.fream.plugin.PluginApi;
import org.fream.plugin.SemVer;
import org.fream.system.BackendVersion;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * The plugin folder as the admin UI sees it: what the last start decided, a check before a restart, confirmations
 */
@Service
public class PluginLaunchService {

    private final ObjectProvider<PluginBootstrap.Launch> launch;
    private final BackendVersion backendVersion;

    public PluginLaunchService(ObjectProvider<PluginBootstrap.Launch> launch, BackendVersion backendVersion) {
        this.launch = launch;
        this.backendVersion = backendVersion;
    }

    /**
     * Plugin folder of this start
     * @return PluginDirectory
     */
    public PluginDirectory directory() {
        PluginBootstrap.Launch started = launch.getIfAvailable();
        return started != null ? started.directory() : PluginDirectory.fromEnvironment();
    }

    /**
     * Error of the launcher at this start, the server then runs without plugins, null if none
     */
    public String startError() {
        PluginBootstrap.Launch started = launch.getIfAvailable();
        return started == null ? null : started.error();
    }

    /**
     * state.json as it is now, the last start's decision plus confirmations made since
     */
    public synchronized LaunchState state() {
        return LaunchState.read(directory().stateFile());
    }

    /**
     * What the next start would decide, nothing is moved or written
     */
    public synchronized LaunchState check() throws IOException {
        return PluginLauncher.prepare(directory(), SemVer.parse(PluginApi.VERSION), backendVersion.semVer(), true).state();
    }

    /**
     * Confirms, or withdraws loading a plugin that is not trusted-signed, applies at the next start
     */
    public synchronized LaunchRecord accept(String pluginId, boolean accept) throws IOException {
        return PluginLauncher.accept(directory(), pluginId, accept, SemVer.parse(PluginApi.VERSION), backendVersion.semVer());
    }
}
