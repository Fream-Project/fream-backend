package org.fream.user;

import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository interface for User entity
 * Extends JpaRepository to provide CRUD operations and custom queries
 */
public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    /**
     * Find a UserEntity by username, role assignments are loaded eagerly
     * @param username Username of the UserEntity to find
     * @return Optional containing the UserEntity if found, empty -> if not found
     */
    @Query("SELECT u FROM UserEntity u WHERE u.username = :username")
    Optional<UserEntity> findByUsername(String username);

    /**
     * Ids of users whose name contains term, case-insensitive, % and _ in the term are literal
     */
    @Query("SELECT u.id FROM UserEntity u WHERE LOWER(u.username) LIKE LOWER(CONCAT('%', :term, '%')) ESCAPE '\\'")
    List<UUID> searchIdsByUsername(@Param("term") String term);

    /**
     * Find a UserEntity by ID
     * @param id UUID of the UserEntity to find
     * @return Optional containing the UserEntity if found, empty -> if not found
     */
    @NonNull Optional<UserEntity> findById(@NonNull UUID id);

    /**
     * Find all UserEntities
     * @return List of all UserEntities
     */
    @NonNull List<UserEntity> findAll();

    /**
     * Check if a UserEntity exists by UUID
     * @param id UUID of the UserEntity to check
     * @return true if the UserEntity exists, false otherwise
     */
    @Override
    boolean existsById(@NonNull UUID id);

    /**
     * Check if a UserEntity exists by username
     * @param username Username of the UserEntity to check
     * @return true if the UserEntity exists, false otherwise
     */
    boolean existsByUsername(String username);
}