package org.fream.api.runtime;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.api.dto.RuntimeReleaseForm;
import org.fream.settings.SettingsServiceInterface;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Tests of GithubRuntimeApiProvider
 */
class GithubRuntimeApiProviderTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final GithubRuntimeApiProvider provider =
            new GithubRuntimeApiProvider(mock(SettingsServiceInterface.class), mapper);

    /**
     * Helper Method: GitHub release JSON with assets
     * @param assetNames: String array file names of the assets
     * @return JsonNode
     */
    private JsonNode release(String... assetNames) throws Exception {
        StringBuilder assets = new StringBuilder();
        for (String name : assetNames) {
            if (!assets.isEmpty()) assets.append(',');
            assets.append("{\"name\":\"").append(name).append("\",\"size\":42,")
                    .append("\"browser_download_url\":\"https://example.org/").append(name).append("\"}");
        }
        return mapper.readTree("{\"tag_name\":\"1.4.4\",\"name\":\"1.4.4\",\"published_at\":\"2026-07-25T00:25:27Z\","
                + "\"assets\":[" + assets + "]}");
    }

    /**
     * Plain tar is picked and packages are skipped
     */
    @Test
    void plainTarIsPickedAndPackagesAreSkipped() throws Exception {
        Optional<RuntimeReleaseForm> form = provider.parseReleaseNode("owner/repo", release(
                "tool_1.4.4-1_amd64_debian-12.deb", "tool-1.4.4.fc44.x86_64.rpm", "tool-1.4.4-zipapp.tar"));

        assertTrue(form.isPresent());
        assertEquals("tool-1.4.4-zipapp.tar", form.get().archiveFilename());
    }

    /**
     * First supported asset wins
     */
    @Test
    void firstSupportedAssetWins() throws Exception {
        Optional<RuntimeReleaseForm> form = provider.parseReleaseNode("owner/repo", release(
                "tool.sha512sum", "tool.tar.gz", "tool.tar"));

        assertEquals("tool.tar.gz", form.orElseThrow().archiveFilename());
    }

    /**
     * Release without archive has no asset
     */
    @Test
    void releaseWithoutArchiveHasNoAsset() throws Exception {
        assertTrue(provider.parseReleaseNode("owner/repo", release("tool.deb", "tool.sha512sum", "tarball.txt")).isEmpty());
        assertTrue(provider.parseReleaseNode("owner/repo", release()).isEmpty());
    }
}
