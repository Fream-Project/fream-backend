package org.fream.gamemanagement;

import org.fream.api.APIException;
import org.fream.api.dto.RuntimeReleaseForm;
import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.runtime.GameRuntime;
import org.fream.gamemanagement.database.runtime.GameRuntimeServiceInterface;
import org.fream.gamemanagement.database.runtime.RuntimeSource;
import org.fream.gamemanagement.database.runtime.RuntimeSourceServiceInterface;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.mediamanagement.MultipartFileUpload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * REST Controller managing runtime release sources and downloaded runtime compatibility packages
 */
@RestController
@RequestMapping("/api/gm")
@RequiredArgsConstructor
@Slf4j
public class RuntimeController {

    private final RuntimeSourceServiceInterface runtimeSourceService;
    private final GameRuntimeServiceInterface gameRuntimeService;
    private final MediaServiceInterface mediaService;
    private final GameExecutorServiceInterface gameExecutorService;
    private final TaskProgressServiceInterface taskProgressService;

    /**
     * Body of a new release source
     */
    public record AddRuntimeSourceForm(String name, String providerName, String repoIdentifier, String category) {}
    /**
     * Body of a runtime download from a source
     */
    public record DownloadRuntimeForm(UUID sourceId, String versionTag, String downloadUrl, String archiveFilename, long sizeBytes) {}

    @GetMapping("/runtime-sources")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getAllSources() {
        return ResponseEntity.ok(runtimeSourceService.getAllSources());
    }

    /**
     * Creates a release source
     * @param form: AddRuntimeSourceForm
     * @return ResponseEntity source
     */
    @PostMapping("/runtime-sources/add")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RUNTIMES)
    public ResponseEntity<?> addSource(@RequestBody AddRuntimeSourceForm form) {
        RuntimeSource entity = runtimeSourceService.createSource(
                form.name(),
                form.providerName(),
                form.repoIdentifier(),
                form.category()
        );
        return ResponseEntity.ok(entity);
    }

    /**
     * Deletes a release source
     * @param id: UUID of the source
     * @return ResponseEntity ok
     */
    @PostMapping("/runtime-sources/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RUNTIMES)
    public ResponseEntity<?> removeSource(@RequestParam UUID id) {
        runtimeSourceService.deleteSource(id);
        return ResponseEntity.ok("Runtime source removed!");
    }

    /**
     * Releases of a source
     * @param sourceId: UUID of the source
     * @param limit: int maximum number
     * @return ResponseEntity list of releases, 502 when the provider fails
     */
    @GetMapping("/runtime-sources/{sourceId}/releases")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getReleasesForSource(@PathVariable UUID sourceId, @RequestParam(defaultValue = "10") int limit) {
        try {
            List<RuntimeReleaseForm> releases = runtimeSourceService.fetchReleasesForSource(sourceId, limit);
            return ResponseEntity.ok(releases);
        } catch (APIException e) {
            log.error("[RuntimeController] Failed to fetch releases for source ID {}", sourceId, e);
            return ResponseEntity.status(400).body("Error fetching releases: " + e.getMessage());
        }
    }

    @GetMapping("/runtimes/installed")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getInstalledRuntimes() {
        List<? extends GameRuntime> installedRuntimes = gameRuntimeService.getInstalledRuntimes();
        return ResponseEntity.ok(installedRuntimes);
    }

    /**
     * Downloads a release as runtime
     * @param form: DownloadRuntimeForm source and release
     * @return ResponseEntity runtime, 404 unknown source, 409 installed already
     */
    @PostMapping("/runtimes/download")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RUNTIMES)
    public ResponseEntity<?> downloadRuntime(@RequestBody DownloadRuntimeForm form) {
        Optional<? extends RuntimeSource> sourceOpt = runtimeSourceService.getSourceById(form.sourceId());
        if (sourceOpt.isEmpty()) {
            return ResponseEntity.status(404).body("Runtime source not found");
        }

        RuntimeSource source = sourceOpt.get();

        if (isInstalled(source.getName(), source.getCategory(), form.versionTag())) {
            return ResponseEntity.status(400)
                    .body("Runtime " + source.getName() + " (" + form.versionTag() + ") is already installed on the server.");
        }

        String safeSource = source.getName().replaceAll("[^a-zA-Z0-9._-]", "");
        String safeVersion = form.versionTag().replaceAll("[^a-zA-Z0-9._-]", "");
        String taskName = "download-runtime-" + safeSource + "-" + safeVersion;

        taskProgressService.startTask(taskName, "Starting download of " + source.getName() + " (" + form.versionTag() + ")...");

        CompletableFuture.runAsync(() -> {
            try {
                log.info("[RuntimeController] Background download started for runtime '{}' ({})", source.getName(), form.versionTag());
                taskProgressService.sendUpdate(taskName, "Downloading runtime package (" + String.format("%.1f", form.sizeBytes() / (1024.0 * 1024.0)) + " MB)...");

                Media downloadedMedia = mediaService.downloadAndSaveFromUrl(form.downloadUrl(), MediaCategory.RUNTIME);
                if (downloadedMedia != null) {
                    GameRuntime runtime = gameRuntimeService.registerRuntime(
                            source.getName(),
                            form.versionTag(),
                            source.getCategory()
                    );
                    gameRuntimeService.markAsInstalled(
                            runtime.getId(),
                            downloadedMedia.getId(),
                            form.archiveFilename(),
                            form.sizeBytes()
                    );
                    taskProgressService.finishTask(taskName, "Successfully installed " + source.getName() + " " + form.versionTag());
                } else {
                    taskProgressService.finishTask(taskName, "Failed to download runtime package.");
                }
            } catch (Exception e) {
                log.error("[RuntimeController] Error downloading runtime release", e);
                taskProgressService.finishTask(taskName, "Error downloading runtime: " + e.getMessage());
            }
        });

        return ResponseEntity.ok(Map.of("taskName", taskName, "message", "Download started in background."));
    }

    /**
     * Adds a runtime from a file the admin uploads, e.g. firmware or emulator builds not on GitHub
     * File stored as is, ON_RUNTIME_INSTALL steps of the executor decide what happens with it
     * {DOWNLOADED_ENTITY_n} keeps the file extension
     */
    @PostMapping("/runtimes/upload")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RUNTIMES)
    public ResponseEntity<?> uploadRuntime(@RequestParam("file") MultipartFile file,
                                           @RequestParam("name") String name,
                                           @RequestParam("versionTag") String versionTag,
                                           @RequestParam("category") String category) {
        String cleanName = name.trim();
        String cleanVersion = versionTag.trim();
        String cleanCategory = category.trim();
        if (cleanName.isEmpty() || cleanVersion.isEmpty() || cleanCategory.isEmpty()) {
            return ResponseEntity.badRequest().body("Name, version and category are required.");
        }
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body("The uploaded file is empty.");
        }
        if (isInstalled(cleanName, cleanCategory, cleanVersion)) {
            return ResponseEntity.status(400)
                    .body("Runtime " + cleanName + " (" + cleanVersion + ") is already installed on the server.");
        }
        try {
            Media media = mediaService.uploadMedia(MultipartFileUpload.of(file), MediaCategory.RUNTIME);
            GameRuntime runtime = gameRuntimeService.registerRuntime(cleanName, cleanVersion, cleanCategory);
            GameRuntime installed = gameRuntimeService.markAsInstalled(
                    runtime.getId(), media.getId(), media.getOriginalFilename(), file.getSize());
            log.info("[RuntimeController] Runtime '{}' ({}) uploaded: {} ({} bytes)",
                    cleanName, cleanVersion, media.getOriginalFilename(), file.getSize());
            return ResponseEntity.ok(installed);
        } catch (IOException | IllegalArgumentException e) {
            log.error("[RuntimeController] Runtime upload failed", e);
            return ResponseEntity.status(500).body("Upload failed: " + e.getMessage());
        }
    }

    /**
     * Helper Method: Runtime with name, category and version installed
     * @param name: String name
     * @param category: String category
     * @param versionTag: String version
     * @return true if installed
     */
    private boolean isInstalled(String name, String category, String versionTag) {
        return gameRuntimeService.getInstalledRuntimes().stream()
                .anyMatch(r -> r.getName().equalsIgnoreCase(name)
                        && r.getCategory().equalsIgnoreCase(category)
                        && versionTag.equalsIgnoreCase(r.getVersionTag()));
    }

    /**
     * Deletes a runtime no executor uses
     * @param id: UUID of the runtime
     * @return ResponseEntity ok, 409 when used
     */
    @PostMapping("/runtimes/remove")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_RUNTIMES)
    public ResponseEntity<?> removeRuntime(@RequestParam UUID id) {
        boolean isUsedByExecutor = gameExecutorService.findAll().stream()
                .map(GameExecutor::getOperator)
                .filter(CompatibilityRuntimeOperator.class::isInstance)
                .map(CompatibilityRuntimeOperator.class::cast)
                .anyMatch(op -> op.getRuntimeIds() != null && op.getRuntimeIds().contains(id));

        if (isUsedByExecutor) {
            return ResponseEntity.status(400)
                    .body("Cannot delete runtime: It is currently linked to one or more Game Executors! Remove or update the executor(s) first.");
        }

        gameRuntimeService.deleteRuntime(id);
        return ResponseEntity.ok("Runtime deleted successfully.");
    }

    /**
     * One runtime
     * @param id: UUID of the runtime
     * @return ResponseEntity runtime or 404
     */
    @GetMapping("/runtimes/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getRuntimeById(@PathVariable UUID id) {
        return gameRuntimeService.getRuntimeById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}