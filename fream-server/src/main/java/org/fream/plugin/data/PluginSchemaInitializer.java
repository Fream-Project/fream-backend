package org.fream.plugin.data;

import org.fream.plugin.PluginChecks;
import org.fream.plugin.PluginCodeRules;
import org.fream.plugin.launch.LaunchRecord;
import org.fream.plugin.launch.PluginBootstrap;
import org.fream.plugin.launch.PluginDirectory;
import jakarta.persistence.Entity;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;

/**
 * Runs before Hibernate maps the entities, see {@link PluginDataConfig}: backs up the database if plugins were
 * installed / updated at this start, creates every plugin's schema and runs its Flyway migrations
 * (db/plugin/<id>/), a plugin whose migration fails is rejected (see {@link #problems()}), the server starts
 */
@Slf4j
@Component(PluginSchemaInitializer.BEAN_NAME)
public class PluginSchemaInitializer implements InitializingBean {

    public static final String BEAN_NAME = "pluginSchemaInitializer";

    private final DataSource dataSource;
    private final ObjectProvider<PluginBootstrap.Launch> launch;
    private final ResourceLoader resourceLoader;
    private final PluginBackupService backupService;
    private final Map<String, String> problems = new LinkedHashMap<>();
    private final List<String> warnings = new ArrayList<>();

    public PluginSchemaInitializer(DataSource dataSource, ObjectProvider<PluginBootstrap.Launch> launch,
                                   ResourceLoader resourceLoader, PluginBackupService backupService) {
        this.dataSource = dataSource;
        this.launch = launch;
        this.resourceLoader = resourceLoader;
        this.backupService = backupService;
    }

    /**
     * Plugins whose database step failed, with the reason, they are rejected
     */
    public Map<String, String> problems() {
        return Map.copyOf(problems);
    }

    /**
     * E.g, a failed backup
     */
    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    /**
     * Creates the schemas of the loaded plugins before JPA
     */
    @Override
    public void afterPropertiesSet() {
        PluginBootstrap.Launch started = launch.getIfAvailable();
        TreeSet<String> ids = new TreeSet<>();
        List<String> installedNow = new ArrayList<>();
        if (started != null && started.result() != null) {
            for (LaunchRecord r : started.result().state().plugins().values()) {
                if (r.loaded()) {
                    ids.add(r.id());
                    if (r.installedNow()) installedNow.add(r.id());
                }
            }
        }
        ids.addAll(entityPluginIds());
        if (ids.isEmpty()) {
            return;
        }
        if (!installedNow.isEmpty()) {
            PluginDirectory directory = started.directory();
            try {
                backupService.backup(directory, String.join("_", installedNow));
            } catch (Exception e) {
                String warning = "No database backup before installing " + installedNow + ": " + e.getMessage();
                warnings.add(warning);
                log.warn("[Plugins] {}", warning);
            }
        }
        boolean upperCase;
        try (Connection c = dataSource.getConnection()) {
            upperCase = c.getMetaData().storesUpperCaseIdentifiers();
        } catch (SQLException e) {
            log.error("[Plugins] database not reachable, plugin schemas not prepared", e);
            ids.forEach(id -> problems.put(id, "Database not reachable: " + e.getMessage()));
            return;
        }
        for (String id : ids) {
            String schema = PluginCodeRules.databaseName(PluginSchema.of(id), upperCase);
            try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
                s.execute("CREATE SCHEMA IF NOT EXISTS " + schema);
                Flyway.configure(resourceLoader.getClassLoader())
                        .dataSource(dataSource)
                        .schemas(schema)
                        .defaultSchema(schema)
                        .createSchemas(false)
                        .locations("classpath:" + PluginSchema.migrationLocation(id))
                        .failOnMissingLocations(false)
                        .load()
                        .migrate();
            } catch (Exception e) {
                problems.put(id, "Database migration failed: " + e.getMessage());
                log.error("[Plugins] database step of {} failed", id, e);
            }
        }
    }

    /**
     * Plugins with entities on the classpath, also built-in ones that did not come through the launcher, their
     * entities are checked here, a built-in plugin breaking the rules stops the start, a programming error
     */
    private List<String> entityPluginIds() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.setResourceLoader(resourceLoader);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        List<String> ids = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(PluginChecks.PLUGIN_PACKAGE_ROOT.substring(0,
                PluginChecks.PLUGIN_PACKAGE_ROOT.length() - 1))) {
            String className = definition.getBeanClassName();
            String rest = className.substring(PluginChecks.PLUGIN_PACKAGE_ROOT.length());
            if (!rest.contains(".")) continue;
            String id = rest.substring(0, rest.indexOf('.')).replace('_', '-');
            try {
                Class<?> type = Class.forName(className, false, resourceLoader.getClassLoader());
                List<String> violations = PluginCodeRules.checkEntity(type, id);
                if (!violations.isEmpty()) {
                    throw new IllegalStateException("Plugin entity breaks the rules: " + violations);
                }
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
            if (!ids.contains(id)) ids.add(id);
        }
        return ids;
    }
}
