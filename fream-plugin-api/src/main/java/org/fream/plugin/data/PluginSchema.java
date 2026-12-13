package org.fream.plugin.data;

/**
 * Where the own tables of a plugin live, database schema plugin_<id with _>
 * Server creates it before the entities are mapped and drops it when an admin deletes the plugin data
 * Rules checked before loading
 * every Entity names this schema in Table, JoinTable, CollectionTable and SecondaryTable
 * entity names start with <id with _>_ like example_Item, entity names are global, use it in JPQL
 * no relations to entities of the core or other plugins, refer by id and clean up on their events
 * table changes as Flyway SQL migrations in db/plugin/<id>/, run before the entities are mapped
 * without migrations Hibernate creates the tables itself
 * Small plugins need no tables at all, see PluginDataStores
 */
public final class PluginSchema {

    /**
     * Prefix of plugin schemas
     */
    public static final String PREFIX = "plugin_";
    /**
     * Folder of the migrations in the jar
     */
    public static final String MIGRATIONS = "db/plugin/";

    private PluginSchema() {
    }

    /**
     * Schema of a plugin
     * @param pluginId: String id of the plugin
     * @return String schema name
     */
    public static String of(String pluginId) {
        return PREFIX + pluginId.replace('-', '_');
    }

    /**
     * Migration folder of a plugin
     * @param pluginId: String id of the plugin
     * @return String folder in the jar
     */
    public static String migrationLocation(String pluginId) {
        return MIGRATIONS + pluginId;
    }
}
