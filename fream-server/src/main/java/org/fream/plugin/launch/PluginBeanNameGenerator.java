package org.fream.plugin.launch;

import org.fream.plugin.PluginChecks;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;

/**
 * Bean names of plugin classes are their fully qualified class names: two plugins with a class of the same simple
 * name, e.g. both a "PluginConfig" would otherwise get the same bean name and the whole server would not start
 * Core classes keep the default names, explicitly named beans keep their name
 */
public class PluginBeanNameGenerator extends AnnotationBeanNameGenerator {

    private final FullyQualifiedAnnotationBeanNameGenerator qualified = new FullyQualifiedAnnotationBeanNameGenerator();

    /**
     * Full class name as bean name, plugins can not clash with core beans
     * @param definition: BeanDefinition
     * @param registry: BeanDefinitionRegistry
     * @return String name
     */
    @Override
    public String generateBeanName(BeanDefinition definition, BeanDefinitionRegistry registry) {
        String className = definition.getBeanClassName();
        if (className != null && className.startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT)) {
            return qualified.generateBeanName(definition, registry);
        }
        return super.generateBeanName(definition, registry);
    }
}
