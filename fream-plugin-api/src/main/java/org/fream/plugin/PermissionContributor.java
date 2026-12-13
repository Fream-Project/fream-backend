package org.fream.plugin;

import java.util.List;

/**
 * Declares rights and limits of the core or a plugin, server collects all contributors
 */
public interface PermissionContributor {

    /**
     * Rights of the contributor
     * @return List of rights
     */
    List<PermissionDefinition> getPermissions();

    /**
     * Limits of the contributor
     * @return List of limits, empty by default
     */
    default List<LimitDefinition> getLimits() {
        return List.of();
    }
}
