package org.fream.gamemanagement;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Packs game folders into chunks with manifest.sha256 that libraries hold and clients download
 * Runs fream-packer.sh of the repository, same script admins use by hand, so the format exists once
 * Calls block until the script ends, interrupting the thread stops it
 */
public interface GamePackerInterface {

    /**
     * Chunk size when none is given
     */
    String DEFAULT_CHUNK_SIZE = "50M";

    /**
     * Packs a folder, a single top folder in source is left out so the game files sit at the root
     * @param source: Path folder with the game
     * @param target: Path folder for the chunks, must not exist or be empty
     * @param chunkSize: String e.g. 50M, 1G or bytes, null for DEFAULT_CHUNK_SIZE
     * @param tmpDir: Path for temporary files of the script, null for the system one
     * @param output: Consumer gets every line the script prints, may be null
     * @throws IllegalArgumentException missing source, used target, invalid chunk size
     * @throws PackerException script failed, message has its last lines
     */
    void pack(Path source, Path target, String chunkSize, Path tmpDir, Consumer<String> output)
            throws IOException, InterruptedException;

    /**
     * Checks manifest, every checksum and every archive of a packed folder
     * @param packed: Path packed folder
     * @param output: Consumer gets every line the script prints, may be null
     * @throws PackerException folder is no complete intact package
     */
    void verify(Path packed, Consumer<String> output) throws IOException, InterruptedException;

    /**
     * Programs the script needs that this server lacks, like bash, tar, gzip
     * @return List of missing programs, empty when it can pack
     */
    List<String> missingTools();

    /**
     * Packer script failed
     */
    class PackerException extends IOException {
        public PackerException(String message) {
            super(message);
        }
    }
}
