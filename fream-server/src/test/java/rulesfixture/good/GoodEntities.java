package rulesfixture.good;

import jakarta.persistence.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Entities that follow the plugin rules, package outside the scanned packages: never mapped in tests
 */
public final class GoodEntities {

    private GoodEntities() {
    }

    /**
     * Entity with own relations and embedded values
     */
    @Entity(name = "shop_Item")
    @Table(name = "item", schema = "plugin_shop")
    public static class Item {
        @Id UUID id;
        // a core user by id: fine
        UUID userId;
        @ManyToOne Category category;
        @OneToMany List<Tag> tags;
        @ElementCollection @CollectionTable(name = "item_names", schema = "PLUGIN_SHOP") Set<String> names;
        @Embedded Price price;
        @ManyToMany @JoinTable(name = "item_tag", schema = "plugin_shop") List<Tag> more;
    }

    /**
     * Entity related to Item
     */
    @Entity(name = "shop_Category")
    @Table(name = "category", schema = "plugin_shop")
    public static class Category {
        @Id UUID id;
    }

    /**
     * Entity related to Item
     */
    @Entity(name = "shop_Tag")
    @Table(name = "tag", schema = "plugin_shop")
    public static class Tag {
        @Id UUID id;
    }

    /**
     * Embedded value
     */
    @Embeddable
    public static class Price {
        long cents;
    }

    /**
     * Not an entity: no rules
     */
    public static class Helper {
        org.fream.user.UserEntity anything;
    }
}
