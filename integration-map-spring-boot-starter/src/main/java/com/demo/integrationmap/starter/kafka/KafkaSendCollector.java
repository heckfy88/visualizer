package com.demo.integrationmap.starter.kafka;

import com.demo.integrationmap.IntegrationInfo;
import com.demo.integrationmap.bytecode.FieldOrigins;
import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.bytecode.SendSite;
import com.demo.integrationmap.model.KafkaInfo;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.ResolvedBy;
import com.demo.integrationmap.model.WarningCode;
import com.demo.integrationmap.starter.BytecodeScan;
import com.demo.integrationmap.starter.OperationCollector;
import com.demo.integrationmap.starter.OperationDraft;
import com.demo.integrationmap.starter.ScanContext;
import com.demo.integrationmap.starter.support.Descriptions;
import com.demo.integrationmap.starter.support.Types;
import org.objectweb.asm.Type;
import org.springframework.core.Ordered;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KAFKA_OUT: {@code send(...)} calls on {@code KafkaOperations} in app code, found in bytecode. Sends in
 * one method to the same topic are one operation.
 */
public class KafkaSendCollector implements OperationCollector, Ordered {

    private static final Pattern JAVA_LAMBDA = Pattern.compile("^lambda\\$(.+)\\$\\d+$");
    private static final Pattern KOTLIN_LAMBDA = Pattern.compile("^(.+)\\$lambda\\$\\d+$");

    @Override
    public String name() {
        return "отправки в Kafka";
    }

    @Override
    public int getOrder() {
        return 40;
    }

    @Override
    public void collect(ScanContext context) {
        // sends are found after the bytecode index exists
    }

    @Override
    public void afterBytecode(ScanContext context, BytecodeScan scan) {
        TopicResolver resolver = new TopicResolver(context, new FieldOrigins(scan.index().source()));
        Map<String, OperationDraft> byMethodAndTopic = new LinkedHashMap<>();
        int unresolved = 0;
        for (SendSite site : scan.sendSites()) {
            MethodRef ref = site.method();
            Class<?> owner;
            try {
                owner = ClassUtils.forName(ref.ownerClassName(), context.classLoader());
            } catch (Throwable e) {
                continue;
            }
            String displayMethod = displayMethodName(ref.name());
            Method javaMethod = findMethod(owner, ref, displayMethod);
            IntegrationInfo info = javaMethod == null ? null : Descriptions.info(javaMethod);
            String declaredTopic = info == null || info.topic().isBlank() ? null : context.resolvePlaceholders(info.topic());

            TopicResolver.Resolution resolution = resolver.resolve(site.topic(), owner);
            String location = owner.getName() + "#" + displayMethod + (site.line() > 0 ? ":" + site.line() : "");
            List<OperationDraft.PendingWarning> warnings = new ArrayList<>();
            if (!resolution.resolved() && declaredTopic != null) {
                resolution = new TopicResolver.Resolution(declaredTopic, ResolvedBy.ANNOTATION,
                        declaredTopic.equals(info.topic()) ? null : info.topic(), null);
            } else if (resolution.resolved() && declaredTopic != null && !declaredTopic.equals(resolution.topic())) {
                warnings.add(new OperationDraft.PendingWarning(WarningCode.ANNOTATION_MISMATCH, location,
                        "В @IntegrationInfo указан топик '" + declaredTopic + "', а код отправляет в '"
                                + resolution.topic() + "'. Используется топик из кода."));
            }
            String key = resolution.resolved() ? ref + "|" + resolution.topic() : ref + "|#" + (++unresolved);
            OperationDraft draft = byMethodAndTopic.get(key);
            if (draft == null) {
                draft = new OperationDraft(OperationKind.KAFKA_OUT);
                draft.ownerClass = owner;
                draft.methodName = displayMethod;
                draft.parameterTypeNames = javaMethod != null && javaMethod.getName().equals(ref.name())
                        ? Types.simpleNames(javaMethod.getParameterTypes())
                        : Arrays.stream(Type.getArgumentTypes(ref.descriptor())).map(t -> simple(t.getClassName())).toList();
                draft.idTail = ":" + (resolution.resolved() ? resolution.topic() : "unresolved-" + unresolved);
                draft.op.kafka = KafkaInfo.send(resolution.topic(), resolution.resolvedBy(),
                        resolution.topicSource());
                draft.op.handler = owner.getName() + "#" + displayMethod;
                draft.op.location = location;
                if (javaMethod != null) {
                    draft.op.description = Descriptions.describe(javaMethod, owner);
                }
                Class<?> payload = payloadType(context, site, info, resolver);
                draft.payloadType = payload;
                if (payload == null || Types.isUnstructured(payload)) {
                    draft.payloadUnknown = true;
                    draft.warnings.add(new OperationDraft.PendingWarning(WarningCode.UNKNOWN_PAYLOAD, location,
                            payload == null ? "Тип сообщения этой отправки не найден. Укажите его через @IntegrationInfo(payload = ...)."
                                    : "Сообщение имеет тип " + payload.getSimpleName() + ", поэтому его структура неизвестна."));
                }
                if (!resolution.resolved()) {
                    draft.warnings.add(new OperationDraft.PendingWarning(WarningCode.UNRESOLVED_TOPIC, location,
                            resolution.problem() + " Укажите его через @IntegrationInfo(topic = \"...\")."));
                }
                draft.warnings.addAll(warnings);
                byMethodAndTopic.put(key, draft);
                context.add(draft);
            }
            draft.sendSites.add(site);
        }
    }

    private static Class<?> payloadType(ScanContext context, SendSite site, IntegrationInfo info, TopicResolver resolver) {
        if (info != null && info.payload() != void.class) {
            return info.payload();
        }
        if (site.payloadType() != null) {
            try {
                return ClassUtils.forName(site.payloadType(), context.classLoader());
            } catch (Throwable ignored) {
                // fall back to the template type
            }
        }
        return resolver.templateValueType(site.template());
    }

    /** {@code lambda$publish$0} (Java) and {@code publish$lambda$0} (Kotlin) belong to {@code publish}. */
    static String displayMethodName(String name) {
        Matcher java = JAVA_LAMBDA.matcher(name);
        if (java.matches()) {
            return java.group(1);
        }
        Matcher kotlin = KOTLIN_LAMBDA.matcher(name);
        if (kotlin.matches()) {
            return kotlin.group(1);
        }
        return name;
    }

    private static Method findMethod(Class<?> owner, MethodRef ref, String displayName) {
        Method byName = null;
        try {
            for (Method method : owner.getDeclaredMethods()) {
                if (method.getName().equals(ref.name()) && Type.getMethodDescriptor(method).equals(ref.descriptor())
                        && !method.isSynthetic()) {
                    return method;
                }
                if (method.getName().equals(displayName) && !method.isSynthetic() && byName == null) {
                    byName = method;
                }
            }
        } catch (Throwable ignored) {
            return null;
        }
        return byName;
    }

    private static String simple(String className) {
        String s = className.substring(className.lastIndexOf('.') + 1);
        return StringUtils.hasText(s) ? s : className;
    }
}
