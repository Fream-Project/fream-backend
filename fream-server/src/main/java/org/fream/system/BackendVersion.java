package org.fream.system;

import org.fream.plugin.SemVer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Version of this backend, from the Maven build, unknown when started from the IDE without a Maven build
 */
@Component
public class BackendVersion {

    static final String UNKNOWN = "unknown";

    private final String text;
    private final SemVer version;

    public BackendVersion(ObjectProvider<BuildProperties> buildProperties) {
        BuildProperties build = buildProperties.getIfAvailable();
        String raw = build != null ? build.getVersion() : null;
        SemVer parsed = null;
        if (raw != null) {
            try {
                parsed = SemVer.parse(raw);
            } catch (IllegalArgumentException ignored) {
                // e.g. "0.8.0-SNAPSHOT" is valid, but a broken value must not stop the server
            }
        }
        this.version = parsed;
        this.text = raw != null ? raw : UNKNOWN;
    }

    /**
     * As given by the build, or "unknown".
     */
    public String text() {
        return text;
    }

    /**
     * Parsed version, empty if unknown
     */
    public Optional<SemVer> semVer() {
        return Optional.ofNullable(version);
    }
}
