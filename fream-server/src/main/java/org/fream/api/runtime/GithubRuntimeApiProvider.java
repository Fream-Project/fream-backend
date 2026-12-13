package org.fream.api.runtime;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.api.APIException;
import org.fream.api.dto.RuntimeReleaseForm;
import org.fream.settings.Setting;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Runtime API Provider for fetching releases directly from GitHub Repositories
 */
@Service
@Slf4j
public class GithubRuntimeApiProvider extends AbstractRuntimeApiProvider {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private boolean initialized = false;

    /**
     * Constructor injecting required services and Spring's central ObjectMapper
     * @param settingsService Service managing dynamic application settings
     * @param objectMapper Central Spring-managed Jackson ObjectMapper
     */
    public GithubRuntimeApiProvider(SettingsServiceInterface settingsService, ObjectMapper objectMapper) {
        super(settingsService);
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getProviderName() {
        return "GITHUB";
    }

    @Override
    public List<SettingDefinition> getInitialSettings() {
        List<SettingDefinition> settings = new ArrayList<>(super.getInitialSettings());
        settings.add(SettingDefinition.secret("GitHub Personal Access Token (Optional)", "github_api_token", SettingCategory.API, ""));
        return settings;
    }

    /**
     * Marks the provider ready, GitHub needs no setup
     */
    @Override
    public void initialize() {
        this.initialized = true;
        log.info("[GitHub Runtime API] Provider initialized.");
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * Fetches releases for a given GitHub repository with support for multi-page pagination
     * @param repoIdentifier GitHub repository identifier in "owner/repo" format
     * @param limit Maximum number of releases, 0 or negative fetches all
     * @return List of parsed RuntimeReleaseForm objects
     * @throws APIException On invalid repo format or network/parsing errors
     */
    @Override
    public List<RuntimeReleaseForm> fetchReleases(String repoIdentifier, int limit) throws APIException {

        // Check if Repo Identifier is valid: Owner/Repo Format
        if (repoIdentifier == null || !repoIdentifier.contains("/")) {
            throw new APIException(getProviderName(), "Invalid repository identifier. Expected format 'owner/repo'");
        }

        // Analyze each Result Page
        List<RuntimeReleaseForm> results = new ArrayList<>();
        int page = 1;
        int perPage = (limit > 0 && limit < 100) ? limit : 100;
        // GitHub allows max 10 result Pages
        int maxPages = 10;

        try {
            // Iterate throw GitHub Release Pages
            while (page <= maxPages) {
                // Create Request URL
                String url = "https://api.github.com/repos/" + repoIdentifier + "/releases?per_page=" + perPage + "&page=" + page;
                // Execute API Request
                JsonNode releasesNode = executeGithubApiRequest(url);

                // Check if execution Results are present
                if (!releasesNode.isArray() || releasesNode.isEmpty()) {
                    break;
                }

                // For each Release
                for (JsonNode releaseNode : releasesNode) {
                    // Parse Release and add it to results
                    parseReleaseNode(repoIdentifier, releaseNode).ifPresent(results::add);

                    // Check limit
                    // 0 -> no limit
                    if (limit > 0 && results.size() >= limit) {
                        break;
                    }
                }

                // Check if last Page or limit is reached
                if (releasesNode.size() < perPage || (limit > 0 && results.size() >= limit)) {
                    break;
                }

                // Count Pages
                page++;
            }

            // Return founded Releases
            return results;
        } catch (Exception e) {
            log.error("[GitHub Runtime API] Error fetching releases for {}: {}", repoIdentifier, e.getMessage());
            throw new APIException(getProviderName(), "Failed to fetch releases: " + e.getMessage());
        }
    }

    /**
     * Latest release of a GitHub repository
     * @param repoIdentifier: String owner/repo
     * @return RuntimeReleaseForm of the latest release
     * @throws APIException invalid identifier or request failed
     */
    @Override
    public RuntimeReleaseForm fetchLatestRelease(String repoIdentifier) throws APIException {

        // Check if Repo Identifier is valid: Owner/Repo Format
        if (repoIdentifier == null || !repoIdentifier.contains("/")) {
            throw new APIException(getProviderName(), "Invalid repository identifier. Expected format 'owner/repo'");
        }

        // Create Request URL for latest Release
        String url = "https://api.github.com/repos/" + repoIdentifier + "/releases/latest";
        try {
            // Execute API Request
            JsonNode releaseNode = executeGithubApiRequest(url);
            // Parse Result and return it
            return parseReleaseNode(repoIdentifier, releaseNode)
                    .orElseThrow(() -> new APIException(getProviderName(),
                            "No valid archive asset found in latest release for " + repoIdentifier));
        } catch (Exception e) {
            throw new APIException(getProviderName(), "Failed to fetch latest release: " + e.getMessage());
        }
    }

    /**
     * Helper Function for parsing GitHub Release
     * @param repoIdentifier: Repo Identifier on GitHub: owner/repo
     * @param releaseNode: API Request Response
     * @return Runtime Release Form
     */
    Optional<RuntimeReleaseForm> parseReleaseNode(String repoIdentifier, JsonNode releaseNode) {
        // Get Tag from Release
        String tag = releaseNode.path("tag_name").asText();
        // Get Name from Release
        String name = releaseNode.path("name").asText(tag);
        // Get Published Date from Release
        String publishedAtStr = releaseNode.path("published_at").asText();
        // Create LocalDateTime Object from Published Date String
        LocalDateTime publishedAt = null;
        if (!publishedAtStr.isBlank()) {
            publishedAt = ZonedDateTime.parse(publishedAtStr).toLocalDateTime();
        }

        // Get Assets of Release
        JsonNode assetsNode = releaseNode.path("assets");
        if (!assetsNode.isArray()) return Optional.empty();

        // Analyze each Asset
        for (JsonNode asset : assetsNode) {
            // Get File Name
            String originalFilename = asset.path("name").asText();
            String lowerFilename = originalFilename.toLowerCase();

            // Check Assets for Supported Data Types
            if (lowerFilename.endsWith(".tar.gz") || lowerFilename.endsWith(".tar.xz") ||
                    lowerFilename.endsWith(".tar.bz2") || lowerFilename.endsWith(".tar") ||
                    lowerFilename.endsWith(".zip") ||
                    lowerFilename.endsWith(".7z") || lowerFilename.endsWith(".appimage") ||
                    lowerFilename.endsWith(".bin")) {

                // Get Download URL and Size of Asset
                String downloadUrl = asset.path("browser_download_url").asText();
                long size = asset.path("size").asLong(0);

                // Return Optional with the founded Asset and other Informations
                return Optional.of(new RuntimeReleaseForm(
                        repoIdentifier, tag, name, downloadUrl, originalFilename, size, publishedAt));
            }
        }

        return Optional.empty();
    }

    /**
     * Helper Method executing GitHub API Request
     * @param url: Request URL String
     * @return JsonNode Response Entity
     * @throws APIException: Throws API Exception
     * @throws IOException: if something with HttpClient send or ObjectMapper went wrong
     * @throws InterruptedException: if something with HttpClient send went wrong
     */
    private JsonNode executeGithubApiRequest(String url) throws APIException, IOException, InterruptedException {
        // Build Http Request
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Fream-Server")
                .GET()
                .timeout(Duration.ofSeconds(10));

        // Add Authorization to Request
        Optional<Setting> tokenSetting = settingsService.findByKey("github_api_token");
        if (tokenSetting.isPresent() && !tokenSetting.get().getValue().isBlank()) {
            builder.header("Authorization", "Bearer " + tokenSetting.get().getValue().trim());
        }

        // Send Request
        HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());

        // Check if Request Failed
        if (response.statusCode() != 200) {
            throw new APIException(getProviderName(), "HTTP Error " + response.statusCode() + " for URL: " + url);
        }

        // Return Body of Response
        return objectMapper.readTree(response.body());
    }
}