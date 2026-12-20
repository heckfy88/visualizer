package com.demo.integrationmap.starter;

import com.demo.integrationmap.model.Descriptor;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringApplicationHook;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a service's descriptor without starting the service. The map's {@code describe} command runs it in a JVM
 * of its own, on the service's class path plus this starter:
 * <pre>
 * java -Dintegration-map.offline.main-class=com.acme.Application -Dintegration-map.offline.out=service.json \
 *      -cp … com.demo.integrationmap.starter.OfflineDescriber [--spring.profiles.active=stage] [--property=value]…
 * </pre>
 * The service's main method runs as usual until the application context is loaded: configuration is read with
 * the given arguments, profiles and conditions apply. Then, the way Spring's AOT processing does it, the context is
 * refreshed for analysis only: bean definitions are registered, but no bean of the service is created and no web
 * server starts, so nothing connects to a database, Kafka or anything else. The usual scan then runs on the bean
 * definitions (see {@link ScanContext#offline()}).
 */
public final class OfflineDescriber {

    /** The service's main class (the {@code Start-Class} of its jar). */
    public static final String MAIN_CLASS_PROPERTY = "integration-map.offline.main-class";
    /** Where to write the descriptor JSON. */
    public static final String OUT_PROPERTY = "integration-map.offline.out";
    /** Starts the last line of the output when the descriptor could not be built; the rest of the line is why. */
    public static final String FAILURE_MARKER = "INTEGRATION-MAP-FAILED: ";

    private OfflineDescriber() {
    }

    /** The descriptor and the counts for the log line. */
    public record Result(Descriptor descriptor, String summary) {
    }

    /** Exit code 0: written; 1: failed (the reason is on stderr); 2: bad usage. */
    public static void main(String[] args) {
        String mainClass = System.getProperty(MAIN_CLASS_PROPERTY);
        String out = System.getProperty(OUT_PROPERTY);
        if (mainClass == null || mainClass.isBlank() || out == null || out.isBlank()) {
            System.err.println("Usage: java -D" + MAIN_CLASS_PROPERTY + "=<main class> -D" + OUT_PROPERTY
                    + "=<file.json> -cp <service class path + starter> " + OfflineDescriber.class.getName()
                    + " [--property=value]...");
            System.exit(2);
            return;
        }
        int status;
        try {
            Result result = describe(ClassUtils.forName(mainClass.trim(), ClassUtils.getDefaultClassLoader()), args);
            // rendered the way the endpoint renders it (DescriptorHolder), so the file matches what export saves
            String json = DescriptorScanner.toJson(result.descriptor()).toString();
            Files.writeString(Path.of(out), json, StandardCharsets.UTF_8);
            System.out.println("Integration map: " + result.summary());
            status = 0;
        } catch (Throwable e) {
            e.printStackTrace();
            System.err.flush();
            System.out.println(FAILURE_MARKER + reason(e));
            status = 1;
        }
        // the service's code may have left non-daemon threads behind
        System.exit(status);
    }

    /** The outermost meaningful message and the root cause's, on one line. */
    static String reason(Throwable e) {
        Throwable top = e;
        while ((top instanceof InvocationTargetException || top.getClass() == RuntimeException.class)
                && top.getCause() != null && top.getCause() != top) {
            top = top instanceof InvocationTargetException ite ? ite.getTargetException() : top.getCause();
        }
        Throwable root = top;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String text = message(top);
        if (root != top) {
            text += " ← " + message(root);
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String message(Throwable e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
    }

    /**
     * Loads the application of this main class with these arguments, without creating its beans, and scans it.
     *
     * @param mainClass a class with {@code main(String[])} that runs a {@link SpringApplication}, or the
     *                  application's primary source if it has no main method
     */
    public static Result describe(Class<?> mainClass, String... args) {
        Hook hook = new Hook();
        ConfigurableApplicationContext loaded = SpringApplication.withHook(hook, () -> load(mainClass, args));
        if (!(loaded instanceof GenericApplicationContext context)) {
            throw new IllegalStateException("Unsupported application context " + loaded.getClass().getName()
                    + ": only contexts based on GenericApplicationContext can be analyzed without starting them.");
        }
        try {
            context.refreshForAotProcessing(new RuntimeHints());
            ConfigurableListableBeanFactory beanFactory = context.getBeanFactory();
            if (!beanFactory.hasEmbeddedValueResolver()) {
                // what a normal refresh adds when no PropertySourcesPlaceholderConfigurer did
                beanFactory.addEmbeddedValueResolver(context.getEnvironment()::resolvePlaceholders);
            }
            IntegrationMapProperties properties = Binder.get(context.getEnvironment())
                    .bind("integration-map", IntegrationMapProperties.class)
                    .orElseGet(IntegrationMapProperties::new);
            DescriptorBuilder builder = new DescriptorBuilder(context, properties,
                    collectors(hook.webApplicationType, context.getClassLoader()), null, true);
            Descriptor descriptor = builder.build();
            return new Result(descriptor, builder.summary());
        } finally {
            try {
                // only infrastructure beans (post-processors) were created
                context.getBeanFactory().destroySingletons();
            } catch (Throwable ignored) {
                // nothing to clean up after a failed refresh
            }
        }
    }

    /** Runs the main method (or the primary source) until {@link Hook} abandons the run with the loaded context. */
    private static ConfigurableApplicationContext load(Class<?> mainClass, String[] args) throws Exception {
        Method main = ReflectionUtils.findMethod(mainClass, "main", String[].class);
        try {
            if (main != null && Modifier.isStatic(main.getModifiers())) {
                ReflectionUtils.makeAccessible(main);
                main.invoke(null, (Object) args);
            } else {
                new SpringApplication(mainClass).run(args);
            }
        } catch (SpringApplication.AbandonedRunException e) {
            return e.getApplicationContext();
        } catch (InvocationTargetException e) {
            if (e.getTargetException() instanceof SpringApplication.AbandonedRunException abandoned) {
                return abandoned.getApplicationContext();
            }
            throw e;
        }
        throw new IllegalStateException(mainClass.getName() + ".main returned without running a SpringApplication.");
    }

    /**
     * The collectors {@link IntegrationMapAutoConfiguration} would create for this application, made by name so
     * a collector whose library the service lacks is never loaded.
     */
    static List<OperationCollector> collectors(WebApplicationType webApplicationType, ClassLoader classLoader) {
        List<String> names = new ArrayList<>();
        if (webApplicationType == WebApplicationType.SERVLET
                && present("org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping", classLoader)) {
            names.add("com.demo.integrationmap.starter.mvc.MvcCollector");
        }
        if (present("org.springframework.cloud.openfeign.FeignClient", classLoader)
                && present("org.springframework.web.bind.annotation.RequestMapping", classLoader)) {
            names.add("com.demo.integrationmap.starter.feign.FeignCollector");
        }
        if (present("org.springframework.kafka.annotation.KafkaListener", classLoader)) {
            names.add("com.demo.integrationmap.starter.kafka.KafkaListenerCollector");
            names.add("com.demo.integrationmap.starter.kafka.KafkaSendCollector");
        }
        if (present("org.springframework.scheduling.annotation.Scheduled", classLoader)) {
            names.add("com.demo.integrationmap.starter.scheduling.ScheduledCollector");
        }
        List<OperationCollector> collectors = new ArrayList<>();
        for (String name : names) {
            try {
                collectors.add((OperationCollector) ClassUtils.forName(name, OfflineDescriber.class.getClassLoader())
                        .getDeclaredConstructor().newInstance());
            } catch (ReflectiveOperationException | LinkageError e) {
                throw new IllegalStateException("Collector " + name + " could not be created: " + e, e);
            }
        }
        AnnotationAwareOrderComparator.sort(collectors);
        return collectors;
    }

    private static boolean present(String className, ClassLoader classLoader) {
        return ClassUtils.isPresent(className, classLoader);
    }

    /**
     * Stops the service's application right after its context is loaded. A Spring Cloud bootstrap context, which
     * runs first when the legacy bootstrap is on, is left alone: it has only framework sources.
     */
    private static final class Hook implements SpringApplicationHook {

        private volatile WebApplicationType webApplicationType;

        @Override
        public SpringApplicationRunListener getRunListener(SpringApplication application) {
            if (frameworkOnly(application)) {
                return new SpringApplicationRunListener() {
                };
            }
            webApplicationType = application.getWebApplicationType();
            application.setRegisterShutdownHook(false);
            return new SpringApplicationRunListener() {
                @Override
                public void contextLoaded(ConfigurableApplicationContext context) {
                    throw new SpringApplication.AbandonedRunException(context);
                }
            };
        }

        private static boolean frameworkOnly(SpringApplication application) {
            for (Object source : application.getAllSources()) {
                String name = source instanceof Class<?> type ? type.getName() : String.valueOf(source);
                if (!name.startsWith("org.springframework.")) {
                    return false;
                }
            }
            return true;
        }
    }
}
