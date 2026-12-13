package org.fream.social.messaging;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Chat entity between n users
 */
@Entity
@Table(name = "chat")
@Getter
public class ChatEntity implements Chat {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Setter
    private Set<UUID> chattersIds;

    /**
     * Time of the newest message, chat lists sort by it, null until the first message / backfill
     */
    @Setter
    private LocalDateTime lastMessageAt;
}
