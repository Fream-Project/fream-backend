package org.fream.user.profilemedia;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of ProfileMediaFormat
 */
class ProfileMediaFormatTest {

    /**
     * Helper Method: Bytes of int values
     * @param values: int array byte values
     * @return byte[] bytes
     */
    private static byte[] bytes(int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < values.length; i++) b[i] = (byte) values[i];
        return b;
    }

    /**
     * Detects by signature
     */
    @Test
    void detectsBySignature() {
        assertEquals(Optional.of(ProfileMediaFormat.PNG), ProfileMediaFormat.detect(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13)));
        assertEquals(Optional.of(ProfileMediaFormat.GIF), ProfileMediaFormat.detect("GIF89a......".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(Optional.of(ProfileMediaFormat.JPEG), ProfileMediaFormat.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1)));
        assertEquals(Optional.of(ProfileMediaFormat.WEBM), ProfileMediaFormat.detect(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 1, 0x42, 0xF7, 0x81)));
        assertEquals(Optional.of(ProfileMediaFormat.MP4), ProfileMediaFormat.detect(bytes(0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm')));
        assertTrue(ProfileMediaFormat.detect("<svg xmlns=..".getBytes(StandardCharsets.US_ASCII)).isEmpty());
        assertTrue(ProfileMediaFormat.detect(new byte[2]).isEmpty());
    }

    /**
     * Slots accept their formats only
     */
    @Test
    void slotsAcceptTheirFormatsOnly() {
        assertTrue(ProfileMediaSlot.FRAME.formats().contains(ProfileMediaFormat.GIF));
        assertFalse(ProfileMediaSlot.PICTURE.formats().contains(ProfileMediaFormat.MP4));
        assertTrue(ProfileMediaSlot.BACKGROUND.formats().contains(ProfileMediaFormat.WEBM));
        assertFalse(ProfileMediaSlot.CARD_BACKGROUND.formats().contains(ProfileMediaFormat.GIF));
        assertEquals(Optional.of(ProfileMediaSlot.CARD_BACKGROUND), ProfileMediaSlot.fromPathName("card-background"));
    }
}
