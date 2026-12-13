package org.fream.social.messaging;

import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for the RawMessageEntity Entities
 */
public interface RawMessageRepository extends JpaRepository<RawMessageEntity, UUID> {

    @NonNull List<RawMessageEntity> findAll();

    /**
     * Messages of a chat
     * @param chatId: UUID chat
     * @return List of messages
     */
    @Query("SELECT r FROM RawMessageEntity r JOIN r.chatIds c WHERE c = :chatId")
    List<RawMessageEntity> findAllByChatId(@Param("chatId") UUID chatId);

    /**
     * Message containing a media id
     * @param mediaId: String media id
     * @return Optional message
     */
    @SuppressWarnings("SqlNoDataSourceInspection")
    @Query(value = "SELECT * FROM raw_message r WHERE r.message LIKE CONCAT('%', :mediaId, '%') LIMIT 1",
            nativeQuery = true)
    Optional<RawMessageEntity> findByMediaId(@Param("mediaId") String mediaId);
}
