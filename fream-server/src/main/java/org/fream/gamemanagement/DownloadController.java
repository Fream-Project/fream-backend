package org.fream.gamemanagement;

import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;

/**
 * Rest Controller for Downloading
 */
@RestController
@RequestMapping("/api/gm/game/download")
public class DownloadController {

    private final org.fream.permission.PermissionService permissions;
    private final org.fream.authentication.JwtAuthenticationFilter auth;

    private final GameServiceInterface gameService;

    public DownloadController(GameServiceInterface gameService,
            org.fream.permission.PermissionService permissions,
            org.fream.authentication.JwtAuthenticationFilter auth) {
        this.auth = auth;
        this.permissions = permissions;
        this.gameService = gameService;
    }

    /**
     * Get Manifest of to manage Game Download
     * Contains Checksums and Chunk File Names of a Game
     * @param gameUUID UUID of the targeted Game
     * @return Response Entity with Manifest
     */
    @GetMapping("/{gameUUID}/manifest")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.GAME_DOWNLOAD)
    public ResponseEntity<?> getManifest(@PathVariable UUID gameUUID, jakarta.servlet.http.HttpServletRequest request) {
        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);

        // Game is present, and visible for the user?
        if (gameOpt.isEmpty() || !permissions.visible(auth.getCurrentUserUUID(request), gameOpt.get())) {
            return ResponseEntity.status(404).body("Game not found");
        }

        // Create Manifest Path
        Path manifestPath = Paths.get(gameOpt.get().getMntPath(), "manifest.sha256");

        // Manifest File present?
        if (!Files.exists(manifestPath)) {
            return ResponseEntity.status(404).body("Game manifest.sha256 not found");
        }

        // Create Resource of Manifest File and return it as ResponseEntity
        Resource resource = new FileSystemResource(manifestPath.toFile());
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .body(resource);
    }

    /**
     * Download Chunk File of a Game
     * @param gameUUID Game UUID of targeted Chunk to be downloaded
     * @param chunkName Chunk Name of the Game
     * @return Response Entity with Chunk File
     */
    @GetMapping("/{gameUUID}/chunk/{chunkName}")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.GAME_DOWNLOAD)
    public ResponseEntity<?> getChunk(@PathVariable UUID gameUUID, @PathVariable String chunkName,
                                      jakarta.servlet.http.HttpServletRequest request) {

        // Prevent Path Traversal
        if (chunkName.contains("/") || chunkName.contains("\\") || chunkName.contains("..")) {
            return ResponseEntity.badRequest().build();
        }

        Optional<? extends Game> gameOpt = gameService.findById(gameUUID);

        // Game exists, and is visible for the user?
        if (gameOpt.isEmpty() || !permissions.visible(auth.getCurrentUserUUID(request), gameOpt.get())) {
            return ResponseEntity.status(404).body("Game not found");
        }

        // Chunk Path
        Path chunkPath = Paths.get(gameOpt.get().getMntPath(), chunkName);
        File chunkFile = chunkPath.toFile();

        // Chunk exists?
        if (!chunkFile.exists()) {
            return ResponseEntity.status(404).body("Chunk not found");
        }


        // Create Chunk File Resource
        Resource resource = new FileSystemResource(chunkFile);

        // Create Headers
        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + chunkFile.getName() + "\"");

        // Return ResponseEntity with Chunk File
        return ResponseEntity.ok()
                .headers(httpHeaders)
                .contentLength(chunkFile.length())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }
}