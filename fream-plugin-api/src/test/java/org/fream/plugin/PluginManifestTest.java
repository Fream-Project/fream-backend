package org.fream.plugin;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests of reading fream-plugin.properties
 */
class PluginManifestTest {

    /**
     * Helper Method: Manifest from text
     * @param text: String properties content
     * @return PluginManifest read
     */
    private static PluginManifest read(String text) throws IOException {
        return PluginManifest.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * All fields and dependencies of a full manifest
     */
    @Test
    void fullManifest() throws IOException {
        PluginManifest m = read("""
                id = steam-shop
                name=Steam Shop äöü
                version=1.0.0
                requiredApi=>=0.1.0 <0.2.0
                requiredBackend=>=0.7.0
                dependency.framework=>=1.0.0
                optionalDependency.extra=
                # a comment
                unknown=ignored
                """);
        assertEquals("steam-shop", m.id());
        assertEquals("Steam Shop äöü", m.name(), "UTF-8");
        assertEquals(">=0.1.0 <0.2.0", m.requiredApi());
        assertEquals(List.of(PluginDependency.required("framework", ">=1.0.0"), PluginDependency.optional("extra", "")),
                m.dependencies().stream().sorted((a, b) -> Boolean.compare(a.optional(), b.optional())).toList());
        PluginDescriptor d = m.toDescriptor();
        assertEquals("steam-shop", d.id());
        assertEquals(2, d.dependencies().size());
    }

    /**
     * Empty manifest gives null fields
     */
    @Test
    void emptyManifestHasNulls() throws IOException {
        PluginManifest m = read("");
        assertNull(m.id());
        assertNull(m.version());
        assertEquals(List.of(), m.dependencies());
    }
}
