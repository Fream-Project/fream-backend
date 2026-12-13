package org.fream.plugin;

/**
 * Right that roles and personal adjustments allow or deny
 * Plugins name theirs plugin.<id>.<name>, plugin.<id>.use is created for every plugin
 * Nobody has a right unless a role or adjustment gives it, roles following the defaults give the grantedByDefault ones
 * @param key: String unique key, e.g. game.download
 * @param name: String display name in the admin UI
 * @param description: String what it allows
 * @param grantedByDefault: boolean given by roles that follow the defaults unless they deny it
 */
public record PermissionDefinition(String key, String name, String description, boolean grantedByDefault) {
}
