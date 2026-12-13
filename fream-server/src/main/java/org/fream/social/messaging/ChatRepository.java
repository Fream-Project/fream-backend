package org.fream.social.messaging;

import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for the ChatEntity Entities
 */
public interface ChatRepository extends JpaRepository<ChatEntity, UUID> {

    @NonNull List<ChatEntity> findAll();
    @NonNull Optional<ChatEntity> findById(@NonNull UUID id);
}
