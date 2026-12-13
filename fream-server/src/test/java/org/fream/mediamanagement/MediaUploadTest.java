package org.fream.mediamanagement;

import org.fream.settings.SettingsServiceInterface;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Uploads through {@link FileUpload}: names from plugins and clients are not trusted
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MediaUploadTest {

    @Autowired
    private MediaServiceInterface mediaService;

    @Autowired
    private SettingsServiceInterface settingsService;

    @TempDir
    Path root;

    /**
     * Setup before each test
     */
    @BeforeEach
    void storeInTempDir() {
        assertTrue(settingsService.updateSettingValue("fream_data_root_path", root.toString()));
    }

    /**
     * Helper Method: Files in the media folder
     * @return List of files
     */
    private List<Path> storedFiles() throws IOException {
        try (Stream<Path> files = Files.walk(root.resolve("media"))) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    /**
     * Content and metadata are stored
     */
    @Test
    void contentAndMetadataAreStored() throws IOException {
        Media media = mediaService.uploadMedia(FileUpload.ofBytes("Cover.PNG", "image/png", new byte[]{9, 8, 7}),
                MediaCategory.GAME_COVER, null);

        Path stored = mediaService.getPhysicalPath(media);
        assertArrayEquals(new byte[]{9, 8, 7}, Files.readAllBytes(stored));
        assertEquals(stored.getParent(), root.resolve("media").resolve("game_cover").toAbsolutePath());
        assertTrue(stored.getFileName().toString().endsWith(".png"), "extension lower case: " + stored);
        assertEquals("Cover.PNG", media.getOriginalFilename());
        assertEquals(3, media.getSizeBytes());
    }

    /**
     * Upload without name gets a neutral name and no extension
     */
    @Test
    void uploadWithoutNameGetsANeutralNameAndNoExtension() throws IOException {
        Media media = mediaService.uploadMedia(FileUpload.ofBytes(null, null, new byte[]{1}), MediaCategory.OTHER, null);
        assertEquals("upload", media.getOriginalFilename());
        Path stored = mediaService.getPhysicalPath(media);
        assertEquals(media.getId().toString(), stored.getFileName().toString());
    }

    /**
     * A directory in the name never ends up in the stored path
     */
    @Test
    void aDirectoryInTheNameNeverEndsUpInTheStoredPath() throws IOException {
        Media media = mediaService.uploadMedia(FileUpload.ofBytes("a.b/c", "text/plain", new byte[]{1}),
                MediaCategory.OTHER, null);
        Path stored = mediaService.getPhysicalPath(media);
        assertEquals(root.resolve("media").resolve("other").toAbsolutePath(), stored.getParent());
        assertEquals(List.of(stored), storedFiles());
    }

    /**
     * Odd extensions are dropped
     */
    @Test
    void oddExtensionsAreDropped() throws IOException {
        for (String name : List.of("x.exe ", "y.ta r", "z." + "a".repeat(17), "w.ä", "v.")) {
            Media media = mediaService.uploadMedia(FileUpload.ofBytes(name, null, new byte[]{1}), MediaCategory.OTHER, null);
            assertEquals(media.getId().toString(), mediaService.getPhysicalPath(media).getFileName().toString(), name);
        }
        Media tarGz = mediaService.uploadMedia(FileUpload.ofBytes("proton.tar.gz", null, new byte[]{1}), MediaCategory.RUNTIME, null);
        assertTrue(mediaService.getPhysicalPath(tarGz).toString().endsWith(".gz"));
    }

    /**
     * Path traversal is refused and nothing is written
     */
    @Test
    void pathTraversalIsRefusedAndNothingIsWritten() throws IOException {
        for (String name : List.of("../../etc/passwd", "..\\..\\boot.ini", "ok/../../x.png")) {
            assertThrows(SecurityException.class, () -> mediaService.uploadMedia(
                    FileUpload.ofBytes(name, null, new byte[]{1}), MediaCategory.OTHER, null), name);
        }
        Files.createDirectories(root.resolve("media"));
        assertEquals(List.of(), storedFiles());
    }

    /**
     * Empty upload is refused
     */
    @Test
    void emptyUploadIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> mediaService.uploadMedia(
                FileUpload.ofBytes("a.png", "image/png", new byte[0]), MediaCategory.OTHER, null));
    }

    /**
     * Owner is stored
     */
    @Test
    void ownerIsStored() throws IOException {
        UUID owner = UUID.randomUUID();
        Media media = mediaService.uploadMedia(FileUpload.ofBytes("a.zip", null, new byte[]{1}), MediaCategory.SAVE_GAME, owner);
        assertEquals(owner, media.getOwnerId());
    }
}
