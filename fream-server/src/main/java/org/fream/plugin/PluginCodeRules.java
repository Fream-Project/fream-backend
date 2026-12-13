package org.fream.plugin;

import org.fream.plugin.data.PluginSchema;
import jakarta.persistence.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rules for the code of a plugin, checked by reflection only, classes loaded without initialisation, nothing runs:
 * no classes in core packages, entities only in the plugin's schema and without relations to core entities
 */
public final class PluginCodeRules {

    private static final String CORE_ROOT = "org.fream.";

    private PluginCodeRules() {
    }

    /**
     * Classes under org.fream must lie in the plugin's package: a class in a core package would be
     * picked up by Spring as part of the core, endpoints, services without the plugin checks
     */
    public static List<String> checkClassNames(List<String> classNames, String pluginId) {
        String own = PluginChecks.packageOf(pluginId) + ".";
        List<String> problems = new ArrayList<>();
        for (String name : classNames) {
            if (name.startsWith(CORE_ROOT) && !name.startsWith(own)) {
                problems.add("Class " + name + " is outside the plugin's package " + PluginChecks.packageOf(pluginId));
            }
        }
        return problems;
    }

    /**
     * Problems of one class of the plugin, only entities / mapped superclasses have rules
     */
    public static List<String> checkEntity(Class<?> type, String pluginId) {
        return checkEntity(type, pluginId, PluginChecks.packageOf(pluginId));
    }

    /**
     * As {@link #checkEntity(Class, String)} with the plugin's package given, tests use other packages
     */
    public static List<String> checkEntity(Class<?> type, String pluginId, String ownPackage) {
        List<String> problems = new ArrayList<>();
        boolean entity = type.isAnnotationPresent(Entity.class);
        if (!entity && !type.isAnnotationPresent(MappedSuperclass.class)) {
            return problems;
        }
        String schema = PluginSchema.of(pluginId);
        String name = type.getSimpleName();
        if (entity) {
            // Entity names are global in JPA: two plugins with an entity "Item", or one named like a core entity
            // would stop the whole server, so they carry the plugin's prefix
            String prefix = pluginId.replace('-', '_') + "_";
            String entityName = type.getAnnotation(Entity.class).name().isEmpty() ? type.getSimpleName()
                    : type.getAnnotation(Entity.class).name();
            if (!entityName.startsWith(prefix)) {
                problems.add("Entity " + name + " must be named with the plugin's prefix: @Entity(name = \"" + prefix
                        + type.getSimpleName() + "\")");
            }
            Table table = type.getAnnotation(Table.class);
            if (table == null || !schema.equalsIgnoreCase(table.schema())) {
                problems.add("Entity " + name + " must declare @Table(schema = \"" + schema + "\")");
            }
            SecondaryTable secondary = type.getAnnotation(SecondaryTable.class);
            if (secondary != null && !schema.equalsIgnoreCase(secondary.schema())) {
                problems.add("Secondary table of " + name + " must be in schema " + schema);
            }
            SecondaryTables secondaries = type.getAnnotation(SecondaryTables.class);
            if (secondaries != null) {
                for (SecondaryTable t : secondaries.value()) {
                    if (!schema.equalsIgnoreCase(t.schema())) {
                        problems.add("Secondary table " + t.name() + " of " + name + " must be in schema " + schema);
                    }
                }
            }
        }
        Class<?> parent = type.getSuperclass();
        if (parent != null && parent != Object.class && !isOwn(parent, ownPackage)
                && (parent.isAnnotationPresent(Entity.class) || parent.isAnnotationPresent(MappedSuperclass.class))) {
            problems.add(name + " extends the core entity " + parent.getName());
        }
        for (Field field : type.getDeclaredFields()) {
            checkMember(field.getName(), field.getGenericType(), field, name, schema, ownPackage, problems);
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getParameterCount() == 0 && method.getName().startsWith("get")) {
                checkMember(method.getName(), method.getGenericReturnType(), method, name, schema, ownPackage, problems);
            }
        }
        return problems;
    }

    /**
     * Helper Method: Field or method type of an entity follows the plugin rules
     * @param member: String name for the message
     * @param genericType: Type of the member
     * @param element: AnnotatedElement with JPA annotations
     * @param owner: String class name
     * @param schema: String plugin table prefix
     * @param ownPackage: String plugin package
     * @param problems: List for problems
     */
    private static void checkMember(String member, Type genericType, java.lang.reflect.AnnotatedElement element,
                                    String owner, String schema, String ownPackage, List<String> problems) {
        boolean relation = element.isAnnotationPresent(ManyToOne.class) || element.isAnnotationPresent(OneToOne.class)
                || element.isAnnotationPresent(OneToMany.class) || element.isAnnotationPresent(ManyToMany.class);
        boolean embedded = element.isAnnotationPresent(Embedded.class) || element.isAnnotationPresent(EmbeddedId.class)
                || element.isAnnotationPresent(ElementCollection.class);
        if (relation || embedded) {
            for (Class<?> target : targets(genericType)) {
                if (target.getName().startsWith("java.") || target.isPrimitive() || target.isEnum() && !target.getName().startsWith(CORE_ROOT)) {
                    continue;
                }
                if (!isOwn(target, ownPackage)) {
                    problems.add(owner + "." + member + " refers to " + target.getName()
                            + " (outside the plugin): store its id instead");
                }
            }
        }
        JoinTable join = element.getAnnotation(JoinTable.class);
        if (join != null && !schema.equalsIgnoreCase(join.schema())) {
            problems.add("Join table of " + owner + "." + member + " must be in schema " + schema);
        }
        CollectionTable collection = element.getAnnotation(CollectionTable.class);
        if (element.isAnnotationPresent(ElementCollection.class)
                && (collection == null || !schema.equalsIgnoreCase(collection.schema()))) {
            problems.add("Collection table of " + owner + "." + member + " must declare @CollectionTable(schema = \"" + schema + "\")");
        }
    }

    /**
     * The classes a member refers to: the type itself or the arguments of a collection / map
     */
    private static List<Class<?>> targets(Type type) {
        List<Class<?>> result = new ArrayList<>();
        if (type instanceof Class<?> c) {
            if (c.isArray()) {
                result.add(c.getComponentType());
            } else if (!java.util.Collection.class.isAssignableFrom(c) && !java.util.Map.class.isAssignableFrom(c)) {
                result.add(c);
            }
        } else if (type instanceof ParameterizedType p) {
            for (Type arg : p.getActualTypeArguments()) {
                result.addAll(targets(arg));
            }
        }
        return result;
    }

    /**
     * Helper Method: Type in the plugin package
     * @param type: Class
     * @param ownPackage: String plugin package
     * @return true if own
     */
    private static boolean isOwn(Class<?> type, String ownPackage) {
        return type.getName().startsWith(ownPackage + ".");
    }

    /**
     * Schema name as the database stores unquoted identifiers
     */
    public static String databaseName(String schema, boolean upperCase) {
        return upperCase ? schema.toUpperCase(Locale.ROOT) : schema.toLowerCase(Locale.ROOT);
    }
}
