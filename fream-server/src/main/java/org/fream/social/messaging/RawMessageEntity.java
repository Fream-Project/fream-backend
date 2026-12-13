package org.fream.social.messaging;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Raw Message Entity
 * Bridge between Chats and MessageInterface
 */
@Entity
@Table(name = "raw_message")
@Getter
public class RawMessageEntity implements RawMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "raw_message_chat_ids", joinColumns = @JoinColumn(name = "raw_message_id"))
    @Column(name = "chat_id")
    @Setter
    private Set<UUID> chatIds = new HashSet<>();

    @Setter
    @Convert(converter = MessageInterfaceConverter.class)
    @Column(columnDefinition = "TEXT")
    private MessageInterface message;
}
