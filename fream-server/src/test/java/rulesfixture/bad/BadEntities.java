package rulesfixture.bad;

import org.fream.api.game.GameProviderIdentifier;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.user.UserEntity;
import jakarta.persistence.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Entities that break the plugin rules on purpose
 */
public final class BadEntities {

    private BadEntities() {
    }

    /**
     * Entity without table
     */
    @Entity
    public static class NoTable {
        @Id UUID id;
    }

    /**
     * Entity on a core table
     */
    @Entity
    @Table(name = "users")
    public static class CoreTable {
        @Id UUID id;
    }

    /**
     * Entity in the schema of another plugin
     */
    @Entity
    @Table(name = "x", schema = "plugin_other")
    public static class OtherSchema {
        @Id UUID id;
    }

    /**
     * Entity with relations to core entities
     */
    @Entity
    @Table(name = "x", schema = "plugin_shop")
    public static class RelationsToCore {
        @Id UUID id;
        @ManyToOne UserEntity owner;
        @OneToMany List<GameEntity> games;
        @ElementCollection @CollectionTable(name = "ids", schema = "plugin_shop") Set<GameProviderIdentifier> ids;
    }

    /**
     * Entity with join and collection tables outside the own schema
     */
    @Entity
    @Table(name = "x", schema = "plugin_shop")
    public static class TablesElsewhere {
        @Id UUID id;
        @ManyToMany @JoinTable(name = "user_roles") List<TablesElsewhere> joined;
        @ElementCollection Set<String> noCollectionTable;
        @ElementCollection @CollectionTable(name = "c", schema = "public") Set<String> otherSchema;
    }

    /**
     * Entity with a secondary table in the core
     */
    @Entity
    @Table(name = "x", schema = "plugin_shop")
    @SecondaryTable(name = "settings")
    public static class SecondaryInCore {
        @Id UUID id;
    }

    /**
     * Entity extending a core entity
     */
    @Entity
    @Table(name = "x", schema = "plugin_shop")
    public static class ExtendsCore extends UserEntity {
    }

    /**
     * Entity with a core relation on a getter
     */
    @Entity
    @Table(name = "x", schema = "plugin_shop")
    public static class GetterRelation {
        @Id UUID id;

        @ManyToOne
        public UserEntity getOwner() {
            return null;
        }
    }
}
