package org.fream.mediamanagement;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of MultipartFileUpload
 */
class MultipartFileUploadTest {

    /**
     * No file gives no upload
     */
    @Test
    void noFileGivesNoUpload() {
        assertNull(MultipartFileUpload.of(null));
    }

    /**
     * Delegates everything
     */
    @Test
    void delegatesEverything() throws Exception {
        FileUpload upload = MultipartFileUpload.of(new MockMultipartFile("file", "save.zip", "application/zip", new byte[]{4, 5}));
        assertEquals("save.zip", upload.originalFilename());
        assertEquals("application/zip", upload.contentType());
        assertEquals(2, upload.size());
        try (InputStream in = upload.openStream()) {
            assertArrayEquals(new byte[]{4, 5}, in.readAllBytes());
        }
    }

    /**
     * Empty multipart is empty
     */
    @Test
    void emptyMultipartIsEmpty() {
        assertTrue(MultipartFileUpload.of(new MockMultipartFile("file", "", null, new byte[0])).isEmpty());
    }
}
