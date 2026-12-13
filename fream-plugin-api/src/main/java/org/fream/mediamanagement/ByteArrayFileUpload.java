package org.fream.mediamanagement;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * Upload held in memory, see FileUpload ofBytes
 */
record ByteArrayFileUpload(String originalFilename, String contentType, byte[] content) implements FileUpload {

    /**
     * Size of the content
     * @return long length of the array
     */
    @Override
    public long size() {
        return content.length;
    }

    /**
     * Stream over the content
     * @return InputStream of the array
     */
    @Override
    public InputStream openStream() {
        return new ByteArrayInputStream(content);
    }
}
