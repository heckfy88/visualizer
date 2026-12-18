package com.demo.integrationmap.starter;

import com.demo.integrationmap.model.Warning;
import com.demo.integrationmap.model.WarningCode;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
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
 */
public final class ScanContext {

    private static final List<String> FRAMEWORK_PREFIXES = List.of(
            "org.springframework.", "org.springdoc.", "io.swagger.", "springfox.",
            "com.demo.integrationmap.");

    private final ConfigurableListableBeanFactory beanFactory;
    private final ConfigurableEnvironment environment;
    private final ClassLoader classLoader;
    private final List<String> appPackages;
    private final List<OperationDraft> drafts = new ArrayList<>();
    private final List<Warning> warnings = new ArrayList<>();
    private Map<String, Class<?>> appBeans;

    public ScanContext(ConfigurableListableBeanFactory beanFactory, ConfigurableEnvironment environment,
                       ClassLoader classLoader, List<String> appPackages) {
        this.beanFactory = beanFactory;
        this.environment = environment;
        this.classLoader = classLoader;
        this.appPackages = List.copyOf(appPackages);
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
