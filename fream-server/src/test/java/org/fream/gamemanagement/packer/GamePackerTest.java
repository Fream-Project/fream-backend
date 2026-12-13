package org.fream.gamemanagement.packer;

import org.fream.gamemanagement.GamePackerInterface.PackerException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The packer service runs the real fream-packer.sh from the jar
 */
class GamePackerTest {

    @TempDir Path dir;
    final GamePacker packer = new GamePacker();

    /**
     * Helper Method: Test game folder
     * @return Path folder
     */
    private Path game() throws Exception {
        Path root = dir.resolve("src/My Game");
        Files.createDirectories(root.resolve("sub"));
        Files.createDirectories(root.resolve("saves"));
        byte[] big = new byte[300_000];
        new Random(1).nextBytes(big);
        Files.write(root.resolve("big.bin"), big);
        Files.writeString(root.resolve("a.txt"), "hello");
        Files.write(root.resolve("sub/b.bin"), new byte[20_000]);
        return dir.resolve("src");
    }

    /**
     * Packs into chunks with a manifest and verifies
     */
    @Test
    void packsIntoChunksWithAManifestAndVerifies() throws Exception {
        assertEquals(List.of(), packer.missingTools(), "this machine has everything the script needs");
        Path out = dir.resolve("library/My Game");
        List<String> lines = new ArrayList<>();
        packer.pack(game(), out, "100000", dir.resolve("tmp"), lines::add);

        List<String> files;
        try (var list = Files.list(out)) {
            files = list.map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertTrue(files.contains("manifest.sha256"), files.toString());
        assertTrue(files.stream().anyMatch(f -> f.matches("chunk_\\d{4}\\.tar\\.gz\\.part\\d{3}")), "the big file is split: " + files);
        assertTrue(files.stream().anyMatch(f -> f.matches("chunk_\\d{4}\\.tar\\.gz")), files.toString());
        assertTrue(lines.contains("Done."), lines.toString());

        packer.verify(out, null);
    }

    /**
     * A damaged chunk fails the check
     */
    @Test
    void aDamagedChunkFailsTheCheck() throws Exception {
        Path out = dir.resolve("out");
        packer.pack(game(), out, null, null, null);
        try (RandomAccessFile f = new RandomAccessFile(out.resolve("chunk_0001.tar.gz").toFile(), "rw")) {
            f.seek(20);
            f.write(f.read() ^ 0xFF);
        }
        PackerException e = assertThrows(PackerException.class, () -> packer.verify(out, null));
        assertTrue(e.getMessage().contains("check failed"), e.getMessage());
    }

    /**
     * Inputs are checked
     */
    @Test
    void inputsAreChecked() throws Exception {
        Path src = game();
        assertThrows(IllegalArgumentException.class, () -> packer.pack(src, dir.resolve("x"), "50 MB", null, null));
        assertThrows(IllegalArgumentException.class, () -> packer.pack(dir.resolve("missing"), dir.resolve("x"), null, null, null));
        Path used = dir.resolve("used");
        Files.createDirectories(used);
        Files.writeString(used.resolve("old.txt"), "x");
        assertThrows(IllegalArgumentException.class, () -> packer.pack(src, used, null, null, null), "never mixed with old chunks");
        assertThrows(IllegalArgumentException.class, () -> packer.verify(dir.resolve("missing"), null));
        assertThrows(PackerException.class, () -> packer.verify(src, null), "no manifest");
    }
}
