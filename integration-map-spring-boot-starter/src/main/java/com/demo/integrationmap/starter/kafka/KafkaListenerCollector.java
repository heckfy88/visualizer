package com.demo.integrationmap.starter.kafka;

import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.model.KafkaInfo;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.WarningCode;
import com.demo.integrationmap.starter.OperationCollector;
import com.demo.integrationmap.starter.OperationDraft;
import com.demo.integrationmap.starter.ScanContext;
import com.demo.integrationmap.starter.support.Descriptions;
import com.demo.integrationmap.starter.support.Types;
import org.springframework.beans.factory.config.BeanExpressionContext;
import org.springframework.beans.factory.config.BeanExpressionResolver;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.SynthesizingMethodParameter;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.TopicPartition;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Headers;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * KAFKA_IN: methods with {@code @KafkaListener} (repeatable), and {@code @KafkaHandler} methods of
 * classes annotated with {@code @KafkaListener}. Topics and groups are resolved the way Spring Kafka
 * resolves them: placeholders first, then SpEL.
 */
public class KafkaListenerCollector implements OperationCollector, Ordered {

    private static final Set<String> NOT_PAYLOAD = Set.of(
            "org.springframework.kafka.support.Acknowledgment",
            "org.apache.kafka.clients.consumer.Consumer",
            "org.springframework.kafka.listener.adapter.ConsumerRecordMetadata",
            "org.springframework.messaging.MessageHeaders",
            "kotlin.coroutines.Continuation");

    @Override
    public String name() {
        return "слушатели Kafka";
    }

    @Override
    public int getOrder() {
        return 30;
    }

    @Override
    public void collect(ScanContext context) {
        context.forEachAppBean((beanName, type) -> {
            Set<KafkaListener> classListeners = AnnotatedElementUtils.findMergedRepeatableAnnotations(type, KafkaListener.class);
            List<Method> methods = new ArrayList<>(Arrays.asList(
                    ReflectionUtils.getUniqueDeclaredMethods(type, ReflectionUtils.USER_DECLARED_METHODS)));
            methods.sort(Comparator.comparing(Method::getName));
            for (Method method : methods) {
                for (KafkaListener listener : AnnotatedElementUtils.findMergedRepeatableAnnotations(method, KafkaListener.class)) {
                    context.add(draft(context, type, method, listener));
                }
                if (!classListeners.isEmpty() && AnnotatedElementUtils.hasAnnotation(method, KafkaHandler.class)) {
                    for (KafkaListener listener : classListeners) {
                        context.add(draft(context, type, method, listener));
                    }
                }
            }
        });
    }

    private OperationDraft draft(ScanContext context, Class<?> type, Method method, KafkaListener listener) {
        OperationDraft draft = new OperationDraft(OperationKind.KAFKA_IN);
        draft.ownerClass = type;
        draft.methodName = method.getName();
        draft.parameterTypeNames = Types.simpleNames(method.getParameterTypes());
        draft.method = method;
        draft.entryMethod = MethodRef.of(method);
        draft.op.handler = type.getName() + "#" + method.getName();
        draft.op.description = Descriptions.describe(method, type);
        draft.op.technical = Descriptions.technical(method, type) ? Boolean.TRUE : null;

        List<String> topics = new ArrayList<>();
        List<String> sources = new ArrayList<>();
        for (String raw : listener.topics()) {
            sources.add(raw);
            resolveAsStrings(context, raw, topics);
        }
        for (TopicPartition partition : listener.topicPartitions()) {
            sources.add(partition.topic());
            resolveAsStrings(context, partition.topic(), topics);
        }
        String pattern = null;
        if (StringUtils.hasText(listener.topicPattern())) {
            Object resolved = resolveExpression(context, listener.topicPattern());
            pattern = resolved instanceof Pattern p ? p.pattern() : String.valueOf(resolved);
        }
        String groupId = asString(resolveExpression(context, listener.groupId()));
        if (!StringUtils.hasText(groupId) && listener.idIsGroup() && StringUtils.hasText(listener.id())) {
            groupId = asString(resolveExpression(context, listener.id()));
        }
        if (!StringUtils.hasText(groupId)) {
            groupId = context.environment().getProperty("spring.kafka.consumer.group-id");
        }
        boolean sourcesDiffer = !sources.equals(topics);
        draft.op.kafka = KafkaInfo.listener(topics, pattern, StringUtils.hasText(groupId) ? groupId : null,
                sourcesDiffer && !sources.isEmpty() ? sources : null,
                pattern != null && !pattern.equals(listener.topicPattern()) ? listener.topicPattern() : null);

        MethodParameter payload = payloadParameter(method, type);
        if (payload == null) {
            draft.payloadUnknown = true;
            draft.warn(WarningCode.UNKNOWN_PAYLOAD, draft.op.handler, "У слушателя нет параметра с сообщением.");
        } else {
            Type payloadType = Types.bodyType(unwrapPayload(ResolvableType.forMethodParameter(payload)));
            draft.payloadType = payloadType;
            if (Types.isUnstructured(payloadType)) {
                draft.payloadUnknown = true;
                draft.warn(WarningCode.UNKNOWN_PAYLOAD, draft.op.handler,
                        "Слушатель принимает " + (payloadType == null ? "нетипизированное значение" : simple(payloadType))
                                + ", поэтому структура сообщения неизвестна. Принимайте DTO, чтобы её описать.");
            }
        }
        return draft;
    }

    /** The {@code @Payload} parameter, else the first one that isn't a header, acknowledgment or metadata. */
    static MethodParameter payloadParameter(Method method, Class<?> type) {
        MethodParameter first = null;
        for (int i = 0; i < method.getParameterCount(); i++) {
            MethodParameter parameter = new SynthesizingMethodParameter(method, i).withContainingClass(type);
            if (parameter.hasParameterAnnotation(Payload.class)) {
                return parameter;
            }
            if (first != null || parameter.hasParameterAnnotation(Header.class) || parameter.hasParameterAnnotation(Headers.class)) {
                continue;
            }
            Class<?> parameterType = parameter.getParameterType();
            if (isMetadata(parameterType)) {
                continue;
            }
            first = parameter;
        }
        return first;
    }

    private static boolean isMetadata(Class<?> type) {
        if (MessageHeaders.class.isAssignableFrom(type)) {
            return true;
        }
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (NOT_PAYLOAD.contains(c.getName())) {
                return true;
            }
            for (Class<?> itf : c.getInterfaces()) {
                if (NOT_PAYLOAD.contains(itf.getName())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code ConsumerRecord<K, V>} → V, {@code Message<T>} → T, {@code List<T>} → T. */
    static ResolvableType unwrapPayload(ResolvableType type) {
        ResolvableType current = type;
        for (int i = 0; i < 4; i++) {
            Class<?> raw = current.resolve();
            if (raw == null) {
                return current;
            }
            if (raw.getName().equals("org.apache.kafka.clients.consumer.ConsumerRecord")) {
                current = current.getGeneric(1);
            } else if (Message.class.isAssignableFrom(raw)) {
                current = current.as(Message.class).getGeneric(0);
            } else if (Collection.class.isAssignableFrom(raw)) {
                current = current.asCollection().getGeneric(0);
            } else {
                return current;
            }
        }
        return current;
    }

    static Object resolveExpression(ScanContext context, String value) {
        if (!StringUtils.hasText(value)) {
            return value;
        }
        String resolved;
        try {
            resolved = context.beanFactory().resolveEmbeddedValue(value);
        } catch (IllegalArgumentException e) {
            resolved = context.resolvePlaceholders(value);
        }
        BeanExpressionResolver resolver = context.beanFactory().getBeanExpressionResolver();
        if (resolver == null || resolved == null || !resolved.contains("#{")) {
            return resolved;
        }
        try {
            return resolver.evaluate(resolved, new BeanExpressionContext(context.expressionBeans(), null));
        } catch (RuntimeException e) {
            return resolved;
        }
    }

    private static void resolveAsStrings(ScanContext context, String raw, List<String> result) {
        Object resolved = resolveExpression(context, raw);
        addAll(resolved, result);
    }

    private static void addAll(Object value, List<String> result) {
        if (value instanceof String s) {
            if (StringUtils.hasText(s)) {
                result.add(s.trim());
            }
        } else if (value instanceof Object[] array) {
            for (Object item : array) {
                addAll(item, result);
            }
        } else if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                addAll(item, result);
            }
        } else if (value != null) {
            result.add(String.valueOf(value));
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String simple(Type type) {
        Class<?> raw = ResolvableType.forType(type).resolve();
        return raw == null ? type.getTypeName() : raw.getSimpleName();
    }
}
