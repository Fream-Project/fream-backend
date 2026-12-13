package org.fream.permission;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the roles
 */
public interface RoleRepository extends JpaRepository<RoleEntity, UUID> {

    /**
     * Admin role
     * @return Optional role
     */
    Optional<RoleEntity> findByAdminRoleTrue();

    /**
     * Role by name, case ignored
     * @param name: String name
     * @return Optional role
     */
    Optional<RoleEntity> findByNameIgnoreCase(String name);

    /**
     * All roles, highest priority first
     * @return List of roles
     */
    List<RoleEntity> findAllByOrderByPriorityDesc();

    /**
     * Roles new users get
     * @return List of roles
     */
    List<RoleEntity> findByAssignToNewUsersTrue();
}
