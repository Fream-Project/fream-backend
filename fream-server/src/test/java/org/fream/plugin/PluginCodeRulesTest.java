package org.fream.plugin;

import org.junit.jupiter.api.Test;
import rulesfixture.bad.BadEntities;
import rulesfixture.good.GoodEntities;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of PluginCodeRules
 */
class PluginCodeRulesTest {

    /**
     * Helper Method: Problems of a good fixture
     * @param type: Class<?> fixture class
     * @return List of problems
     */
    private static List<String> good(Class<?> type) {
        return PluginCodeRules.checkEntity(type, "shop", "rulesfixture.good");
    }

    /**
     * Helper Method: Problems of a bad fixture
     * @param type: Class<?> fixture class
     * @return List of problems
     */
    private static List<String> bad(Class<?> type) {
        return PluginCodeRules.checkEntity(type, "shop", "rulesfixture.bad");
    }

    /**
     * Helper Method: Problem list contains a text
     * @param problems: List<String> problems
     * @param part: String expected text
     */
    private static void has(List<String> problems, String part) {
        assertTrue(problems.stream().anyMatch(p -> p.contains(part)), problems + " lacks '" + part + "'");
    }

    /**
     * Entities following the rules pass
     */
    @Test
    void entitiesFollowingTheRulesPass() {
        for (Class<?> type : List.of(GoodEntities.Item.class, GoodEntities.Category.class, GoodEntities.Tag.class,
                GoodEntities.Price.class, GoodEntities.Helper.class)) {
            assertEquals(List.of(), good(type), type.getSimpleName());
        }
    }

    /**
     * Schema rules
     */
    @Test
    void schemaRules() {
        has(bad(BadEntities.NoTable.class), "must declare @Table(schema = \"plugin_shop\")");
        has(bad(BadEntities.CoreTable.class), "must declare @Table(schema");
        has(bad(BadEntities.OtherSchema.class), "must declare @Table(schema");
        has(bad(BadEntities.SecondaryInCore.class), "Secondary table");
        List<String> tables = bad(BadEntities.TablesElsewhere.class);
        has(tables, "Join table of TablesElsewhere.joined");
        has(tables, "Collection table of TablesElsewhere.noCollectionTable");
        has(tables, "Collection table of TablesElsewhere.otherSchema");
    }

    /**
     * Entity names carry the plugin prefix
     */
    @Test
    void entityNamesCarryThePluginPrefix() {
        has(bad(BadEntities.NoTable.class), "must be named with the plugin's prefix: @Entity(name = \"shop_NoTable\")");
        has(bad(BadEntities.CoreTable.class), "must be named with the plugin's prefix");
        assertTrue(good(GoodEntities.Item.class).isEmpty());
    }

    /**
     * Relations to core entities are refused
     */
    @Test
    void relationsToCoreEntitiesAreRefused() {
        List<String> problems = bad(BadEntities.RelationsToCore.class);
        has(problems, "RelationsToCore.owner refers to org.fream.user.UserEntity");
        has(problems, "RelationsToCore.games refers to org.fream.gamemanagement.database.game.GameEntity");
        has(problems, "RelationsToCore.ids refers to org.fream.api.game.GameProviderIdentifier");
        has(bad(BadEntities.ExtendsCore.class), "extends the core entity org.fream.user.UserEntity");
        has(bad(BadEntities.GetterRelation.class), "getOwner refers to org.fream.user.UserEntity");
    }

    /**
     * Classes in core packages are refused
     */
    @Test
    void classesInCorePackagesAreRefused() {
        List<String> problems = PluginCodeRules.checkClassNames(List.of(
                "org.fream.plugins.shop.ShopPlugin",
                "org.fream.plugins.shop.web.ShopController",
                "org.fream.user.UserController",
                "org.fream.plugins.shopx.Evil",
                "org.fream.plugins.Evil",
                "com.example.shaded.Library"), "shop");
        assertEquals(3, problems.size(), problems.toString());
        has(problems, "org.fream.user.UserController");
        has(problems, "org.fream.plugins.shopx.Evil");
    }

    /**
     * Schema names follow the database
     */
    @Test
    void schemaNamesFollowTheDatabase() {
        assertEquals("PLUGIN_STEAM_SHOP", PluginCodeRules.databaseName("plugin_steam_shop", true));
        assertEquals("plugin_steam_shop", PluginCodeRules.databaseName("PLUGIN_STEAM_SHOP", false));
        assertEquals("plugin_steam_shop", org.fream.plugin.data.PluginSchema.of("steam-shop"));
    }
}
