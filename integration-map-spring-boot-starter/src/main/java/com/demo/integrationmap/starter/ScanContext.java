package com.demo.integrationmap.starter;

import com.demo.integrationmap.model.Warning;
import com.demo.integrationmap.model.WarningCode;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.ClassUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Everything collectors need: the bean factory, the environment, what counts as app code, and where
 * to put operations and warnings.
 * <p>
 * Offline ({@link #offline()}, the {@code describe} command) the bean factory holds bean definitions only:
 * collectors may read definitions, types and configuration, but must not ask for a bean.
 */
public final class ScanContext {

    private static final List<String> FRAMEWORK_PREFIXES = List.of(
            "org.springframework.", "org.springdoc.", "io.swagger.", "springfox.",
            "com.demo.integrationmap.");

    private final ConfigurableListableBeanFactory beanFactory;
    private final ConfigurableEnvironment environment;
    private final ClassLoader classLoader;
    private final List<String> appPackages;
    private final boolean offline;
    private final List<OperationDraft> drafts = new ArrayList<>();
    private final List<Warning> warnings = new ArrayList<>();
    private Map<String, Class<?>> appBeans;
    private ConfigurableBeanFactory expressionBeans;

    public ScanContext(ConfigurableListableBeanFactory beanFactory, ConfigurableEnvironment environment,
                       ClassLoader classLoader, List<String> appPackages) {
        this(beanFactory, environment, classLoader, appPackages, false);
    }

    /**
     * @param offline true when the service is not running and no bean exists (see {@link OfflineDescriber})
     */
    public ScanContext(ConfigurableListableBeanFactory beanFactory, ConfigurableEnvironment environment,
                       ClassLoader classLoader, List<String> appPackages, boolean offline) {
        this.beanFactory = beanFactory;
        this.environment = environment;
        this.classLoader = classLoader;
        this.appPackages = List.copyOf(appPackages);
        this.offline = offline;
    }

    /**
     * True when the descriptor is built from bean definitions, without starting the service: there are no
     * beans to read values from, and asking for one would create it outside a running application.
     */
    public boolean offline() {
        return offline;
    }

    /**
     * The beans SpEL may reach: all of them in a running service; offline only {@code environment},
     * {@code systemProperties} and {@code systemEnvironment}, so evaluating an expression never creates a bean.
     */
    public ConfigurableBeanFactory expressionBeans() {
        if (!offline) {
            return beanFactory;
        }
        if (expressionBeans == null) {
            DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
            beans.setBeanClassLoader(classLoader);
            beans.registerSingleton(ConfigurableApplicationContext.ENVIRONMENT_BEAN_NAME, environment);
            beans.registerSingleton(ConfigurableApplicationContext.SYSTEM_PROPERTIES_BEAN_NAME,
                    environment.getSystemProperties());
            beans.registerSingleton(ConfigurableApplicationContext.SYSTEM_ENVIRONMENT_BEAN_NAME,
                    environment.getSystemEnvironment());
            expressionBeans = beans;
        }
        return expressionBeans;
    }

    public ConfigurableListableBeanFactory beanFactory() {
        return beanFactory;
    }

    public ConfigurableEnvironment environment() {
        return environment;
    }

    public ClassLoader classLoader() {
        return classLoader;
    }

    public List<String> appPackages() {
        return appPackages;
    }

    public List<OperationDraft> drafts() {
        return drafts;
    }

    public List<Warning> warnings() {
        return warnings;
    }

    public void add(OperationDraft draft) {
        drafts.add(draft);
    }

    public void warn(WarningCode code, String operation, String location, String message) {
        warnings.add(Warning.of(code, operation, location, message));
    }

    /** App code: the service's own packages plus {@code integration-map.scan-packages}, minus framework code. */
    public boolean isAppClass(String className) {
        if (className == null) {
            return false;
        }
        for (String prefix : FRAMEWORK_PREFIXES) {
            if (className.startsWith(prefix)) {
                return false;
            }
        }
        for (String pkg : appPackages) {
            if (className.equals(pkg) || className.startsWith(pkg + ".")) {
                return true;
            }
        }
        return false;
    }

    public boolean isAppClass(Class<?> type) {
        return type != null && isAppClass(type.getName());
    }

    /**
     * Beans whose (user) class is app code, by bean name, without creating any bean.
     */
    public Map<String, Class<?>> appBeans() {
        if (appBeans == null) {
            Map<String, Class<?>> result = new LinkedHashMap<>();
            for (String name : beanFactory.getBeanDefinitionNames()) {
                try {
                    BeanDefinition definition = beanFactory.getBeanDefinition(name);
                    if (definition.isAbstract()) {
                        continue;
                    }
                    Class<?> type = beanFactory.getType(name, false);
                    if (type == null) {
                        continue;
                    }
                    Class<?> user = ClassUtils.getUserClass(type);
                    if (isAppClass(user)) {
                        result.put(name, user);
                    }
                } catch (Throwable ignored) {
                    // a bean we can't inspect is just skipped
                }
            }
            appBeans = Collections.unmodifiableMap(result);
        }
        return appBeans;
    }

    public void forEachAppBean(BiConsumer<String, Class<?>> action) {
        appBeans().forEach(action);
    }

    /** Resolves {@code ${...}} placeholders, leaving unresolvable ones as they are. */
    public String resolvePlaceholders(String value) {
        if (value == null) {
            return null;
        }
        return environment.resolvePlaceholders(value);
    }
}
