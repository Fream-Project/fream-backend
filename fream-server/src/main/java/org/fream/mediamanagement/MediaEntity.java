package org.fream.mediamanagement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Implementation of the Media Interface
 */
@Entity
@Table(name = "media")
@Getter
@Setter
@NoArgsConstructor
public class MediaEntity implements Media {

    @Id
    private UUID id;

    private String originalFilename;
    private String storedFilename;
    private String mimeType;
    private long sizeBytes;

    @Enumerated(EnumType.STRING)
    private MediaType mediaType;

    /**
     * Stored by name, see OpenValueConverters, plugin categories are plugin.&lt;id&gt;.&lt;name&gt;.
     */
    private MediaCategory category;

    private String filePath;
    private LocalDateTime uploadDateTime;

    @Column(name = "owner_id")
    private UUID ownerId;

    public MediaEntity(String originalFilename, String storedFilename, String mimeType,
                       long sizeBytes, MediaType mediaType, MediaCategory category, String filePath, UUID ownerId) {
        this.originalFilename = originalFilename;
        this.storedFilename = storedFilename;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.mediaType = mediaType;
        this.category = category;
        this.filePath = filePath;
        this.uploadDateTime = LocalDateTime.now();
        this.ownerId = ownerId;
    }
}