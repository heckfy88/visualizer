package com.demo.integrationmap.starter;

import com.demo.integrationmap.bytecode.BytecodeIndex;
import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.bytecode.SendSite;
import com.demo.integrationmap.bytecode.TriggerWalker;
import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.Operation;
import com.demo.integrationmap.model.ServiceInfo;
import com.demo.integrationmap.model.Warning;
import com.demo.integrationmap.model.WarningCode;
import com.demo.integrationmap.starter.schema.SchemaGenerator;
import com.demo.integrationmap.starter.support.Types;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.PropertyNamingStrategy;
import io.swagger.v3.core.util.Json;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Builds the descriptor: runs the collectors, indexes app bytecode, finds sends, assigns ids, walks
 * triggers and generates schemas. Every step is guarded; a failure becomes a SCAN_FAILED warning.
 */
public class DescriptorBuilder {

    private static final String VERSION = readVersion();

    private final ConfigurableApplicationContext applicationContext;
    private final IntegrationMapProperties properties;
    private final List<OperationCollector> collectors;
    private final ObjectMapper objectMapper;
    private final boolean offline;

    /** Counts of the last build, for the log line. */
    private String summary = "";

    /**
     * @param objectMapper the service's ObjectMapper, or null. Only a copy is ever used.
     */
    public DescriptorBuilder(ConfigurableApplicationContext applicationContext, IntegrationMapProperties properties,
                             List<OperationCollector> collectors, ObjectMapper objectMapper) {
        this(applicationContext, properties, collectors, objectMapper, false);
    }

    /**
     * @param offline the context holds bean definitions only (see {@link ScanContext#offline()})
     */
    DescriptorBuilder(ConfigurableApplicationContext applicationContext, IntegrationMapProperties properties,
                      List<OperationCollector> collectors, ObjectMapper objectMapper, boolean offline) {
        this.applicationContext = applicationContext;
        this.properties = properties;
        this.collectors = collectors;
        this.objectMapper = objectMapper;
        this.offline = offline;
    }

    public Descriptor build() {
        ConfigurableListableBeanFactory beanFactory = applicationContext.getBeanFactory();
        ConfigurableEnvironment environment = applicationContext.getEnvironment();
        ClassLoader classLoader = applicationContext.getClassLoader() != null
                ? applicationContext.getClassLoader() : ClassUtils.getDefaultClassLoader();
        ScanContext context = new ScanContext(beanFactory, environment, classLoader, appPackages(beanFactory), offline);

        for (OperationCollector collector : collectors) {
            try {
                collector.collect(context);
            } catch (Throwable e) {
                context.warn(WarningCode.SCAN_FAILED, null, null,
                        "сборщик " + collector.name() + " упал: " + e + ". Карта этого сервиса неполная.");
            }
        }

        BytecodeScan scan = null;
        try {
            scan = BytecodeScan.create(context);
            for (String failure : scan.failures()) {
                context.warn(WarningCode.SCAN_FAILED, null, null, "Анализ байткода: " + failure);
            }
        } catch (Throwable e) {
            context.warn(WarningCode.SCAN_FAILED, null, null,
                    "Анализ байткода не удался: " + e + ". Отправки в Kafka и связи вызовов не найдены.");
        }
        if (scan != null) {
            for (OperationCollector collector : collectors) {
                try {
                    collector.afterBytecode(context, scan);
                } catch (Throwable e) {
                    context.warn(WarningCode.SCAN_FAILED, null, null, "сборщик " + collector.name() + " упал: " + e);
                }
            }
        }

        List<OperationDraft> drafts = context.drafts();
        IdAssigner.assign(drafts);
        for (OperationDraft draft : drafts) {
            for (OperationDraft.PendingWarning warning : draft.warnings) {
                context.warn(warning.code(), draft.id(), warning.location(), warning.message());
            }
        }

        if (scan != null) {
            walkTriggers(context, scan);
        } else {
            for (OperationDraft draft : drafts) {
                if (draft.kind.isEntry()) {
                    draft.op.triggersComplete = Boolean.FALSE;
                }
            }
        }

        SchemaGenerator schemas = new SchemaGenerator(mapperCopy(), classLoader);
        for (OperationDraft draft : drafts) {
            schemas.register(draft.requestType);
            schemas.register(draft.responseType);
            if (!draft.payloadUnknown) {
                schemas.register(draft.payloadType);
            }
        }
        Map<String, JsonNode> schemaMap = schemas.finish();
        for (String failure : schemas.failures()) {
            context.warn(WarningCode.SCAN_FAILED, null, null, "Генерация схем: " + failure);
        }
        for (OperationDraft draft : drafts) {
            draft.op.request = schemas.ref(draft.requestType, false);
            draft.op.response = schemas.ref(draft.responseType, false);
            if (draft.payloadType != null || draft.payloadUnknown) {
                draft.op.payload = draft.payloadType == null
                        ? new com.demo.integrationmap.model.TypeRef(null, null, null, Boolean.TRUE)
                        : schemas.ref(draft.payloadType, draft.payloadUnknown);
            }
        }

        List<Operation> operations = new ArrayList<>();
        for (OperationDraft draft : drafts) {
            operations.add(draft.op.build());
        }
        operations.sort(Comparator.comparing((Operation o) -> o.kind().ordinal()).thenComparing(Operation::id));
        List<Warning> warnings = new ArrayList<>(context.warnings());

        String name = environment.getProperty("spring.application.name", "application");
        String contextPath = Types.normalizePath(environment.getProperty("server.servlet.context-path", ""));
        ServiceInfo service = new ServiceInfo(name, emptyToNull(properties.getTeam()),
                emptyToNull(properties.getDescription()), contextPath, VERSION);
        summary = String.format("%d operations (%s), %d schemas, %d warnings, %d classes scanned",
                operations.size(), countByKind(operations), schemaMap.size(), warnings.size(),
                scan == null ? 0 : scan.classCount());
        return new Descriptor(Descriptor.FORMAT_VERSION, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                service, operations, schemaMap, warnings);
    }

    private void walkTriggers(ScanContext context, BytecodeScan scan) {
        Map<MethodRef, List<String>> callTargets = new HashMap<>();
        Map<SendSite.Key, String> sendOperations = new HashMap<>();
        for (OperationDraft draft : context.drafts()) {
            for (MethodRef key : draft.callKeys) {
                callTargets.computeIfAbsent(key, k -> new ArrayList<>()).add(draft.id());
            }
            for (SendSite site : draft.sendSites) {
                sendOperations.put(site.key(), draft.id());
            }
        }
        BytecodeIndex index = scan.index();
        TriggerWalker walker = new TriggerWalker(index, callTargets, sendOperations, TriggerWalker.DEFAULT_MAX_DEPTH);
        for (OperationDraft draft : context.drafts()) {
            if (!draft.kind.isEntry() || draft.entryMethod == null) {
                continue;
            }
            BytecodeIndex.MethodModel model = index.method(draft.entryMethod);
            if (model != null && model.firstLine() > 0 && draft.op.location == null) {
                draft.op.location = draft.entryMethod.ownerClassName() + "#" + draft.entryMethod.name() + ":" + model.firstLine();
            }
            try {
                TriggerWalker.Result result = walker.walk(draft.entryMethod);
                draft.op.triggers = new ArrayList<>(result.triggers());
                draft.op.triggersComplete = result.complete();
                if (!result.complete()) {
                    context.warn(WarningCode.TRIGGERS_INCOMPLETE, draft.id(), draft.op.location,
                            "Исходящие вызовы этой точки входа известны не полностью: " + problemRu(result.problem())
                                    + ". В процессе все исходящие вызовы сервиса показаны как возможные.");
                }
            } catch (Throwable e) {
                draft.op.triggers = List.of();
                draft.op.triggersComplete = Boolean.FALSE;
                context.warn(WarningCode.TRIGGERS_INCOMPLETE, draft.id(), draft.op.location,
                        "Не удалось пройти по вызовам этой точки входа: " + e);
            }
        }
    }

    private List<String> appPackages(ConfigurableListableBeanFactory beanFactory) {
        Set<String> packages = new LinkedHashSet<>();
        if (AutoConfigurationPackages.has(beanFactory)) {
            packages.addAll(AutoConfigurationPackages.get(beanFactory));
        }
        for (String extra : properties.getScanPackages()) {
            if (StringUtils.hasText(extra)) {
                packages.add(extra.trim());
            }
        }
        return new ArrayList<>(packages);
    }

    private ObjectMapper mapperCopy() {
        if (objectMapper != null) {
            try {
                return objectMapper.copy();
            } catch (Throwable ignored) {
                // some mapper subclasses can't be copied
            }
        }
        // No Jackson 2 mapper in the context: Spring Boot 4 configures Jackson 3, which swagger-core can't use.
        // Carry over what changes property names, so schemas still match the JSON the service writes.
        ObjectMapper mapper = Json.mapper().copy();
        PropertyNamingStrategy naming = namingStrategy(
                applicationContext.getEnvironment().getProperty("spring.jackson.property-naming-strategy"));
        if (naming != null) {
            mapper.setPropertyNamingStrategy(naming);
        }
        return mapper;
    }

    /**
     * {@code SNAKE_CASE}, {@code snake_case} or a strategy class name of either Jackson
     * ({@code …PropertyNamingStrategies$SnakeCaseStrategy}) → the Jackson 2 strategy; null if unknown.
     */
    static PropertyNamingStrategy namingStrategy(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String name = value.trim();
        name = name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('$')) + 1);
        if (name.endsWith("Strategy")) {
            name = name.substring(0, name.length() - "Strategy".length())
                    .replaceAll("([a-z0-9])([A-Z])", "$1_$2");
        }
        try {
            Object strategy = PropertyNamingStrategies.class.getField(name.toUpperCase(java.util.Locale.ROOT)).get(null);
            return strategy instanceof PropertyNamingStrategy s ? s : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public String summary() {
        return summary;
    }

    private static String countByKind(List<Operation> operations) {
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (Operation operation : operations) {
            counts.merge(operation.kind().name(), 1, Integer::sum);
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((k, v) -> parts.add(v + " " + k));
        return String.join(", ", parts);
    }

    private static String emptyToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static String readVersion() {
        try (InputStream in = DescriptorBuilder.class.getResourceAsStream("/integration-map-version.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String version = props.getProperty("version");
                if (version != null && !version.startsWith("@")) {
                    return version;
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "0.1.0";
    }

    /** Problems from {@link TriggerWalker} are English; the warning is Russian. */
    static String problemRu(String problem) {
        if (problem == null) {
            return "причина неизвестна";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("the bytecode of (.+) was not found").matcher(problem);
        if (m.matches()) {
            return "не найден байткод " + m.group(1);
        }
        m = java.util.regex.Pattern.compile("the call graph is deeper than (\\d+) calls").matcher(problem);
        if (m.matches()) {
            return "граф вызовов глубже " + m.group(1) + " вызовов";
        }
        return problem;
    }
}
