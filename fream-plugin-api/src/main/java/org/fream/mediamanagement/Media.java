package org.fream.mediamanagement;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Interface for MediaEntity
 * Represents a file stored in the Media System
 */
public interface Media {
    UUID getId();
    String getOriginalFilename();
    String getStoredFilename();
    String getMimeType();
    long getSizeBytes();
    MediaType getMediaType();
    MediaCategory getCategory();
    String getFilePath();
    LocalDateTime getUploadDateTime();
    UUID getOwnerId();
}