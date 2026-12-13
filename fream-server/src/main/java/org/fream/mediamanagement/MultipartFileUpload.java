package org.fream.mediamanagement;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/**
 * A multipart upload of a request as {@link FileUpload}, controllers hand these to the services
 */
public record MultipartFileUpload(MultipartFile file) implements FileUpload {

    /**
     * The upload of a request, null if there is none
     */
    public static FileUpload of(MultipartFile file) {
        return file == null ? null : new MultipartFileUpload(file);
    }

    /**
     * File name as sent
     * @return String name
     */
    @Override
    public String originalFilename() {
        return file.getOriginalFilename();
    }

    /**
     * Content type as sent
     * @return String content type
     */
    @Override
    public String contentType() {
        return file.getContentType();
    }

    /**
     * Size of the upload
     * @return long bytes
     */
    @Override
    public long size() {
        return file.getSize();
    }

    @Override
    public boolean isEmpty() {
        return file.isEmpty();
    }

    /**
     * Stream of the upload
     * @return InputStream
     */
    @Override
    public InputStream openStream() throws IOException {
        return file.getInputStream();
    }
}
