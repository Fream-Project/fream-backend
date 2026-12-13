package org.fream.social.comment;

import org.fream.social.messaging.MessageInterface;
import org.fream.social.messaging.MessageInterfaceConverter;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Comment Entity
 */
@Entity
@Table(name = "comment")
@Getter
@Setter
@NoArgsConstructor
public class CommentEntity implements Comment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID writersUUID;

    @Column
    @Size(min = 1, max = 200)
    @NotBlank
    private String commentedType;

    private UUID commentedObjectUUID;

    @Convert(converter = MessageInterfaceConverter.class)
    @Column(columnDefinition = "TEXT")
    private MessageInterface message;

    private LocalDateTime createdAt = LocalDateTime.now();

    public CommentEntity(UUID writersUUID, String commentedType, UUID commentedObjectUUID, MessageInterface message) {
        this.writersUUID = writersUUID;
        this.commentedType = commentedType;
        this.commentedObjectUUID = commentedObjectUUID;
        this.message = message;
        this.createdAt = LocalDateTime.now();
    }
}