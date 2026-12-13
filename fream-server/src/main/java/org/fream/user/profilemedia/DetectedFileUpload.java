package org.fream.user.profilemedia;

import org.fream.mediamanagement.FileUpload;

import java.io.IOException;
import java.io.InputStream;

/**
 * A profile medium upload with the format found in its content: stored under a clean name with the real extension and
 * MIME type, whatever name and type the client sent
 */
record DetectedFileUpload(FileUpload delegate, ProfileMediaFormat format) implements FileUpload {

    /**
     * Name with the extension of the detected format
     * @return String name
     */
    @Override
    public String originalFilename() {
        String original = delegate.originalFilename();
        String base = original == null || original.isBlank() ? "upload" : original;
        // Only the base name: no directories, no odd characters in the stored name
        base = base.replaceAll(".*[/\\\\]", "");
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[^A-Za-z0-9._ -]", "_");
        if (base.isBlank() || base.chars().allMatch(c -> c == '.')) base = "upload";
        return base + "." + format.extension();
    }

    /**
     * Mime type of the detected format
     * @return String content type
     */
    @Override
    public String contentType() {
        return format.mimeType();
    }

    /**
     * Size of the upload
     * @return long bytes
     */
    @Override
    public long size() {
        return delegate.size();
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    /**
     * Stream of the upload
     * @return InputStream
     */
    @Override
    public InputStream openStream() throws IOException {
        return delegate.openStream();
    }
}
