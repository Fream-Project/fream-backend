package org.fream.plugin.data;

import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Plugin schemas and migrations come before Hibernate maps, and updates the tables
 */
@Configuration
public class PluginDataConfig {

    /**
     * Plugin schemas are created before JPA starts
     * @return EntityManagerFactoryDependsOnPostProcessor
     */
    @Bean
    static EntityManagerFactoryDependsOnPostProcessor pluginSchemasBeforeJpa() {
        return new EntityManagerFactoryDependsOnPostProcessor(PluginSchemaInitializer.BEAN_NAME);
    }
}
