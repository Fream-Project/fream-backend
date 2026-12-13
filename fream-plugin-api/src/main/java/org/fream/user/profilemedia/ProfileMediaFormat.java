package org.fream.user.profilemedia;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * File formats accepted for profile media
 * Recognised by their content signature, never by file name or the content type the client sends
 */
public enum ProfileMediaFormat {
    PNG("image/png", "png"),
    GIF("image/gif", "gif"),
    JPEG("image/jpeg", "jpg"),
    WEBM("video/webm", "webm"),
    MP4("video/mp4", "mp4");

    private final String mimeType;
    private final String extension;

    ProfileMediaFormat(String mimeType, String extension) {
        this.mimeType = mimeType;
        this.extension = extension;
    }

    public String mimeType() {
        return mimeType;
    }

    public String extension() {
        return extension;
    }

    /**
     * Format is a video
     * @return true for WEBM and MP4
     */
    public boolean isVideo() {
        return this == WEBM || this == MP4;
    }

    /**
     * Number of leading bytes detect needs
     */
    public static final int SIGNATURE_BYTES = 12;

    private static final byte[] PNG_SIG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] EBML_SIG = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};

    /**
     * Format of a file from its first bytes, APNG is a PNG, Matroska and WebM share the EBML header
     * @param head: byte array first SIGNATURE_BYTES of the file
     * @return Optional format, empty if not accepted
     */
    public static Optional<ProfileMediaFormat> detect(byte[] head) {
        if (head == null) return Optional.empty();
        if (startsWith(head, PNG_SIG)) return Optional.of(PNG);
        if (head.length >= 6) {
            String gif = new String(head, 0, 6, StandardCharsets.US_ASCII);
            if (gif.equals("GIF87a") || gif.equals("GIF89a")) return Optional.of(GIF);
        }
        if (head.length >= 3 && (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return Optional.of(JPEG);
        }
        if (startsWith(head, EBML_SIG)) return Optional.of(WEBM);
        if (head.length >= 8 && new String(head, 4, 4, StandardCharsets.US_ASCII).equals("ftyp")) {
            return Optional.of(MP4);
        }
        return Optional.empty();
    }

    /**
     * Helper Method: Bytes start with a prefix
     * @param data: byte array to check
     * @param prefix: byte array expected start
     * @return true if data starts with prefix
     */
    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length && Arrays.equals(Arrays.copyOf(data, prefix.length), prefix);
    }
}
