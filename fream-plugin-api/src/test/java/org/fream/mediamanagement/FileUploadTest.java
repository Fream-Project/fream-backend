package org.fream.mediamanagement;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of FileUpload from bytes
 */
class FileUploadTest {

    /**
     * Bytes are copied, later changes do not leak in
     */
    @Test
    void bytesAreCopiedSoLaterChangesDoNotLeakIn() throws IOException {
        byte[] content = {1, 2, 3};
        FileUpload upload = FileUpload.ofBytes("a.bin", "application/octet-stream", content);
        content[0] = 99;

        try (InputStream in = upload.openStream()) {
            assertArrayEquals(new byte[]{1, 2, 3}, in.readAllBytes());
        }
        assertEquals(3, upload.size());
        assertFalse(upload.isEmpty());
    }

    /**
     * Stream can be opened more than once
     */
    @Test
    void streamCanBeOpenedMoreThanOnce() throws IOException {
        FileUpload upload = FileUpload.ofBytes("x", null, new byte[]{7});
        try (InputStream first = upload.openStream(); InputStream second = upload.openStream()) {
            assertEquals(7, first.read());
            assertEquals(7, second.read());
            assertEquals(-1, first.read());
        }
    }

    /**
     * Empty content is empty, name and type may be null
     */
    @Test
    void emptyContentIsEmptyAndNameAndTypeMayBeNull() {
        FileUpload upload = FileUpload.ofBytes(null, null, new byte[0]);
        assertTrue(upload.isEmpty());
        assertEquals(0, upload.size());
        assertNull(upload.originalFilename());
        assertNull(upload.contentType());
    }

    /**
     * Null content refused right away
     */
    @Test
    void missingContentIsRefusedAtOnce() {
        assertThrows(NullPointerException.class, () -> FileUpload.ofBytes("a", "b", null));
    }

    /**
     * Names kept as sent, even dangerous ones
     */
    @Test
    void namesAreKeptAsSentEvenIfDangerous() {
        // upload not trusted but reports what was sent, media service cleans the name
        FileUpload upload = FileUpload.ofBytes("../../etc/passwd", "text/plain", new byte[]{1});
        assertEquals("../../etc/passwd", upload.originalFilename());
    }
}
