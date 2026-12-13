package org.fream.user.profilemedia;

import org.fream.mediamanagement.FileUpload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests of DetectedFileUpload
 */
class DetectedFileUploadTest {

    /**
     * Helper Method: PNG upload with a name
     * @param name: String file name
     * @return FileUpload upload
     */
    private static FileUpload named(String name) {
        return FileUpload.ofBytes(name, "application/x-evil", new byte[]{1, 2, 3});
    }

    /**
     * Stored name is clean with the detected extension
     * @param sent: String file name as uploaded
     * @param expected: String stored name
     */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "avatar.png|avatar.gif",
            "NULL|upload.gif",
            "'   '|upload.gif",
            "../../etc/passwd|passwd.gif",
            "C:\\Users\\me\\Bilder\\pic.jpeg|pic.gif",
            "dir.with.dots/name|name.gif",
            "....|upload.gif",
            ".hidden|.hidden.gif",
            "evil<script>.png|evil_script_.gif",
            "Bild ä ö.png|Bild _ _.gif",
            "archive.tar.gz|archive.tar.gif",
            "trailing/|upload.gif",
    })
    void storedNameIsCleanWithTheDetectedExtension(String sent, String expected) {
        assertEquals(expected, new DetectedFileUpload(named(sent), ProfileMediaFormat.GIF).originalFilename());
    }

    /**
     * Type comes from the content and the data is passed through
     */
    @Test
    void typeComesFromTheContentAndTheDataIsPassedThrough() throws Exception {
        DetectedFileUpload upload = new DetectedFileUpload(named("x.png"), ProfileMediaFormat.WEBM);
        assertEquals("video/webm", upload.contentType());
        assertEquals(3, upload.size());
        try (InputStream in = upload.openStream()) {
            assertArrayEquals(new byte[]{1, 2, 3}, in.readAllBytes());
        }
    }
}
