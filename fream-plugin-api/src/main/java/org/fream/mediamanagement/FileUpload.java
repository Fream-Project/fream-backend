package org.fream.mediamanagement;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Uploaded file as the services take it, independent of the web layer
 * Server wraps its multipart uploads, plugins create one from bytes
 * Name and content type come from the uploader and are not trusted
 */
public interface FileUpload {

    /**
     * File name as sent by the uploader
     * @return String name, may be null or contain paths and odd characters
     */
    String originalFilename();

    /**
     * Content type as sent by the uploader
     * @return String content type, may be null
     */
    String contentType();

    /**
     * Size of the upload
     * @return long bytes
     */
    long size();

    /**
     * Upload without content
     * @return true if size is 0
     */
    default boolean isEmpty() {
        return size() <= 0;
    }

    /**
     * Opens the content, caller closes the stream, can be called more than once
     * @return InputStream of the content
     */
    InputStream openStream() throws IOException;

    /**
     * Upload from bytes in memory, the array is copied
     * @param originalFilename: String file name
     * @param contentType: String content type
     * @param content: byte array of the file
     * @return FileUpload in memory
     */
    static FileUpload ofBytes(String originalFilename, String contentType, byte[] content) {
        return new ByteArrayFileUpload(originalFilename, contentType, Objects.requireNonNull(content, "content").clone());
    }
}
