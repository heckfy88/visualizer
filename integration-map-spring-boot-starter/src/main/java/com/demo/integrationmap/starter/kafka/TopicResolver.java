package com.demo.integrationmap.starter.kafka;

import com.demo.integrationmap.bytecode.FieldOrigins;
import com.demo.integrationmap.bytecode.ValueExpr;
import com.demo.integrationmap.model.ResolvedBy;
import com.demo.integrationmap.starter.ScanContext;
import org.objectweb.asm.Type;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Turns the symbolic topic of a send site into a value, using live beans: bean fields, getters on
 * {@code @ConfigurationProperties} beans, and static fields. Never creates beans and never calls
 * anything but trivial getters and configuration-properties getters.
 * <p>
 * Offline there are no beans: a field's value comes from its {@code @Value} (or that of the constructor parameter
 * that sets it), and a {@code @ConfigurationProperties} object is bound from the configuration the way Spring Boot
 * binds it. A value only the running code computes stays unresolved.
 */
final class TopicResolver {

    /** A resolved (or not) topic. */
    record Resolution(String topic, ResolvedBy resolvedBy, String topicSource, String problem) {
        static Resolution unresolved(String problem) {
            return new Resolution(null, ResolvedBy.UNRESOLVED, null, problem);
        }

        boolean resolved() {
            return topic != null;
        }
    }

    private final ScanContext context;
    private final FieldOrigins fieldOrigins;

    TopicResolver(ScanContext context, FieldOrigins fieldOrigins) {
        this.context = context;
        this.fieldOrigins = fieldOrigins;
    }

    Resolution resolve(ValueExpr expr, Class<?> owner) {
        try {
            return doResolve(expr, owner);
        } catch (Throwable e) {
            return Resolution.unresolved("топик не удалось прочитать: " + e);
        }
    }

    private Resolution doResolve(ValueExpr original, Class<?> owner) throws Exception {
        ValueExpr expr = rewriteOuter(original);
        if (expr instanceof ValueExpr.Constant constant) {
            return new Resolution(constant.value(), ResolvedBy.CONSTANT, null, null);
        }
        if (expr instanceof ValueExpr.Field field && field.target() == null) {
            return staticField(field);
        }
        if (expr instanceof ValueExpr.Field field && field.target() instanceof ValueExpr.This self) {
            return beanField(classOf(self), field.owner(), field.name());
        }
        if (expr instanceof ValueExpr.Call call) {
            return call(call, owner);
        }
        if (expr instanceof ValueExpr.Param) {
            return Resolution.unresolved("Топик передаётся параметром метода.");
        }
        if (expr instanceof ValueExpr.Unknown unknown) {
            String reason = unknown.reason();
            if ("string concatenation".equals(reason)) {
                return Resolution.unresolved("Топик собирается во время выполнения (конкатенация строк).");
            }
            return Resolution.unresolved("Топик не читается из кода: " + reasonRu(reason) + ".");
        }
        return Resolution.unresolved("Топик берётся из: " + describe(expr) + ".");
    }

    private Resolution staticField(ValueExpr.Field field) throws ClassNotFoundException, IllegalAccessException {
        Class<?> type = ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader());
        Field f = ReflectionUtils.findField(type, field.name());
        if (f == null || !Modifier.isStatic(f.getModifiers())) {
            return Resolution.unresolved("Статическое поле " + field.name() + " не найдено.");
        }
        ReflectionUtils.makeAccessible(f);
        Object value = f.get(null);
        if (value instanceof String s) {
            return new Resolution(s, ResolvedBy.STATIC_FIELD, null, null);
        }
        return Resolution.unresolved("Статическое поле " + type.getSimpleName() + "." + field.name() + " — не String.");
    }

    private Resolution beanField(Class<?> owner, String fieldOwner, String fieldName) throws ClassNotFoundException, IllegalAccessException {
        if (context.offline()) {
            return offlineField(owner, fieldOwner, fieldName);
        }
        Object bean = liveBean(owner);
        if (bean == null) {
            return Resolution.unresolved("Топик — поле " + owner.getSimpleName() + ", а это не singleton-бин.");
        }
        Class<?> declaring = ClassUtils.forName(fieldOwner.replace('/', '.'), context.classLoader());
        Field f = ReflectionUtils.findField(declaring, fieldName);
        if (f == null) {
            return Resolution.unresolved("Поле " + fieldName + " не найдено.");
        }
        ReflectionUtils.makeAccessible(f);
        Object value = f.get(bean);
        if (value instanceof String s) {
            return new Resolution(s, ResolvedBy.BEAN_FIELD, valueSource(declaring, f), null);
        }
        return Resolution.unresolved("Поле " + declaring.getSimpleName() + "." + fieldName + " во время выполнения "
                + (value == null ? "равно null" : "не String") + ".");
    }

    /** Offline: the field's {@code @Value} (or its constructor parameter's), resolved against the configuration. */
    private Resolution offlineField(Class<?> owner, String fieldOwner, String fieldName) throws ClassNotFoundException {
        Class<?> declaring = ClassUtils.forName(fieldOwner.replace('/', '.'), context.classLoader());
        Field f = ReflectionUtils.findField(declaring, fieldName);
        if (f == null) {
            return Resolution.unresolved("Поле " + fieldName + " не найдено.");
        }
        String source = valueSource(declaring, f);
        if (source == null) {
            return Resolution.unresolved("Топик — поле " + owner.getSimpleName() + "." + fieldName
                    + ": его значение известно только запущенному сервису (дескриптор построен без запуска).");
        }
        Object value = KafkaListenerCollector.resolveExpression(context, source);
        if (value instanceof String topic && !topic.isBlank() && !topic.contains("${") && !topic.contains("#{")) {
            return new Resolution(topic.trim(), ResolvedBy.BEAN_FIELD, source, null);
        }
        return Resolution.unresolved("Топик — поле " + owner.getSimpleName() + "." + fieldName + " из " + source
                + ", а в настройках, с которыми построен дескриптор, этого значения нет.");
    }

    /**
     * Offline stand-in for a live {@code @ConfigurationProperties} bean of this type: a new instance bound from the
     * configuration; null if the type is not one (on the class, or on the {@code @Bean} method that makes it).
     */
    private Object boundProperties(Class<?> type) {
        ConfigurationProperties annotation = AnnotatedElementUtils.findMergedAnnotation(type, ConfigurationProperties.class);
        if (annotation == null) {
            for (String name : context.beanFactory().getBeanNamesForType(type, true, false)) {
                annotation = context.beanFactory().findAnnotationOnBean(name, ConfigurationProperties.class, false);
                if (annotation != null) {
                    break;
                }
            }
        }
        if (annotation == null) {
            return null;
        }
        String prefix = annotation.prefix().isEmpty() ? annotation.value() : annotation.prefix();
        return Binder.get(context.environment()).bindOrCreate(prefix, Bindable.of(type));
    }

    /** The raw {@code @Value} of the field, or of the constructor parameter that sets it. */
    private String valueSource(Class<?> declaring, Field field) {
        Value onField = AnnotatedElementUtils.findMergedAnnotation(field, Value.class);
        if (onField != null) {
            return onField.value();
        }
        for (FieldOrigins.ConstructorParameter origin
                : fieldOrigins.constructorParameters(Type.getInternalName(declaring), field.getName())) {
            for (Constructor<?> constructor : declaring.getDeclaredConstructors()) {
                if (Type.getConstructorDescriptor(constructor).equals(origin.constructorDescriptor())
                        && origin.parameterIndex() < constructor.getParameterCount()) {
                    Value onParam = AnnotatedElementUtils.findMergedAnnotation(
                            constructor.getParameters()[origin.parameterIndex()], Value.class);
                    if (onParam != null) {
                        return onParam.value();
                    }
                }
            }
        }
        return null;
    }

    /** A getter chain: on the bean itself (trivial getters only) or on a configuration-properties bean. */
    private Resolution call(ValueExpr.Call call, Class<?> owner) throws Exception {
        List<ValueExpr.Call> chain = new ArrayList<>();
        ValueExpr root = call;
        while (root instanceof ValueExpr.Call c) {
            chain.add(0, c);
            root = c.target();
        }
        // this.getTopic() where getTopic only returns a field: the field itself
        if (root instanceof ValueExpr.This self && chain.size() == 1) {
            ValueExpr.Call getter = chain.get(0);
            Optional<String> field = fieldOrigins.trivialGetterField(getter.owner(), getter.name(), getter.descriptor());
            if (field.isPresent()) {
                return beanField(classOf(self), getter.owner(), field.get());
            }
        }
        Object target;
        if (root instanceof ValueExpr.This self) {
            target = context.offline() ? boundProperties(classOf(self)) : liveBean(classOf(self));
        } else if (root instanceof ValueExpr.Field field && field.target() instanceof ValueExpr.This self) {
            owner = classOf(self);
            Field f = ReflectionUtils.findField(ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader()), field.name());
            if (f == null) {
                return Resolution.unresolved("Field " + field.name() + " was not found.");
            }
            if (context.offline()) {
                target = boundProperties(f.getType());
                if (target == null) {
                    return Resolution.unresolved("Топик берётся из поля " + owner.getSimpleName() + "." + f.getName()
                            + ": без запущенного сервиса читаются только объекты @ConfigurationProperties.");
                }
            } else {
                Object bean = liveBean(owner);
                if (bean == null) {
                    return Resolution.unresolved("Топик берётся из " + owner.getSimpleName() + ", а это не singleton-бин.");
                }
                ReflectionUtils.makeAccessible(f);
                target = f.get(bean);
            }
        } else if (root == null && !chain.isEmpty()) {
            return Resolution.unresolved("Топик — результат вызова статического метода (" + chain.get(0).name() + ").");
        } else if (root instanceof ValueExpr.Field field && field.target() == null) {
            Class<?> type = ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader());
            Field f = ReflectionUtils.findField(type, field.name());
            if (f == null) {
                return Resolution.unresolved("Field " + field.name() + " was not found.");
            }
            ReflectionUtils.makeAccessible(f);
            target = f.get(null);
        } else {
            return Resolution.unresolved("Топик берётся из: " + describe(call) + ".");
        }
        if (target == null) {
            return Resolution.unresolved("Объект, из которого читается топик, во время выполнения равен null.");
        }
        Object unwrapped = unwrap(target);
        ConfigurationProperties properties = configurationProperties(unwrapped);
        boolean trivialOnly = properties == null;
        StringBuilder path = new StringBuilder(properties == null ? "" : properties.prefix().isEmpty() ? properties.value() : properties.prefix());
        Object current = unwrapped;
        for (ValueExpr.Call getter : chain) {
            if (current == null) {
                return Resolution.unresolved("A getter on the way to the topic returned null.");
            }
            if (trivialOnly) {
                Optional<String> field = fieldOrigins.trivialGetterField(getter.owner(), getter.name(), getter.descriptor());
                if (field.isEmpty()) {
                    return Resolution.unresolved("Топик — результат " + simpleOwner(getter.owner()) + "." + getter.name()
                            + "(), а это не геттер бина @ConfigurationProperties.");
                }
                Field f = ReflectionUtils.findField(current.getClass(), field.get());
                if (f == null) {
                    return Resolution.unresolved("Поле " + field.get() + " не найдено.");
                }
                ReflectionUtils.makeAccessible(f);
                current = f.get(current);
            } else {
                Method method = ReflectionUtils.findMethod(current.getClass(), getter.name());
                if (method == null || method.getParameterCount() != 0) {
                    return Resolution.unresolved("Геттер " + getter.name() + " не найден.");
                }
                ReflectionUtils.makeAccessible(method);
                current = method.invoke(current);
                path.append('.').append(propertyName(getter.name()));
            }
        }
        if (!(current instanceof String topic)) {
            return Resolution.unresolved("Геттер топика вернул " + (current == null ? "null" : "не String") + ".");
        }
        if (properties != null) {
            return new Resolution(topic, ResolvedBy.CONFIG_PROPERTIES, "${" + path + "}", null);
        }
        return new Resolution(topic, ResolvedBy.BEAN_FIELD, null, null);
    }

    /** Inner and anonymous classes reach the outer bean through {@code this$0}: treat it as the outer {@code this}. */
    static ValueExpr rewriteOuter(ValueExpr expr) {
        if (expr instanceof ValueExpr.Field field) {
            ValueExpr target = field.target() == null ? null : rewriteOuter(field.target());
            if (target instanceof ValueExpr.This && field.name().startsWith("this$")
                    && field.descriptor().startsWith("L")) {
                return new ValueExpr.This(field.descriptor().substring(1, field.descriptor().length() - 1));
            }
            return new ValueExpr.Field(target, field.owner(), field.name(), field.descriptor());
        }
        if (expr instanceof ValueExpr.Call call) {
            return new ValueExpr.Call(call.target() == null ? null : rewriteOuter(call.target()), call.owner(),
                    call.name(), call.descriptor());
        }
        return expr;
    }

    private Class<?> classOf(ValueExpr.This self) throws ClassNotFoundException {
        return ClassUtils.forName(self.type().replace('/', '.'), context.classLoader());
    }

    private ConfigurationProperties configurationProperties(Object target) {
        Class<?> type = ClassUtils.getUserClass(target);
        return AnnotatedElementUtils.findMergedAnnotation(type, ConfigurationProperties.class);
    }

    /** {@code getDecisionMade} → {@code decision-made}; record accessors stay as they are, in kebab case. */
    static String propertyName(String getter) {
        String name = getter;
        if (name.startsWith("get") && name.length() > 3 && Character.isUpperCase(name.charAt(3))) {
            name = name.substring(3);
        } else if (name.startsWith("is") && name.length() > 2 && Character.isUpperCase(name.charAt(2))) {
            name = name.substring(2);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('-');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** The singleton bean of this class (or a subclass), unwrapped from AOP proxies; null if there is none. */
    Object liveBean(Class<?> owner) {
        Object found = null;
        for (Map.Entry<String, Class<?>> entry : context.appBeans().entrySet()) {
            if (!owner.isAssignableFrom(entry.getValue())) {
                continue;
            }
            Object singleton = context.beanFactory().getSingleton(entry.getKey());
            if (singleton == null) {
                continue;
            }
            if (found != null && entry.getValue() != owner) {
                continue; // prefer the exact class
            }
            found = singleton;
            if (entry.getValue() == owner) {
                break;
            }
        }
        return found == null ? null : unwrap(found);
    }

    static Object unwrap(Object bean) {
        Object current = bean;
        for (int i = 0; i < 10; i++) {
            Object target = AopProxyUtils.getSingletonTarget(current);
            if (target == null) {
                return current;
            }
            current = target;
        }
        return current;
    }

    /** {@code KafkaTemplate<String, X>} field behind the send → X. */
    Class<?> templateValueType(ValueExpr template) {
        try {
            if (template instanceof ValueExpr.Field field) {
                Class<?> type = ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader());
                Field f = ReflectionUtils.findField(type, field.name());
                if (f != null) {
                    Class<?> operations = ClassUtils.forName("org.springframework.kafka.core.KafkaOperations", context.classLoader());
                    Class<?> value = ResolvableType.forField(f).as(operations).getGeneric(1).resolve();
                    return value == Object.class ? null : value;
                }
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return null;
    }

    private static String describe(ValueExpr expr) {
        if (expr instanceof ValueExpr.Call call) {
            return "вызова " + simpleOwner(call.owner()) + "." + call.name() + "()";
        }
        if (expr instanceof ValueExpr.Field field) {
            return "поля " + simpleOwner(field.owner()) + "." + field.name();
        }
        return "значения, вычисляемого во время выполнения";
    }

    /** Reasons from the bytecode analysis are English keys; the warning is Russian. */
    static String reasonRu(String reason) {
        if (reason == null) {
            return "причина неизвестна";
        }
        if (reason.startsWith("unsupported send overload")) {
            return "неподдерживаемый вариант send" + reason.substring("unsupported send overload".length());
        }
        if (reason.startsWith("result of a method call with arguments")) {
            return "результат вызова метода с аргументами" + reason.substring("result of a method call with arguments".length());
        }
        return switch (reason) {
            case "unreachable code" -> "недостижимый код";
            case "sendDefault uses the template's default topic" -> "sendDefault отправляет в топик по умолчанию из KafkaTemplate";
            case "the ProducerRecord is built somewhere else" -> "ProducerRecord создаётся в другом месте";
            case "send(Message): the topic is in a message header" -> "send(Message): топик задан в заголовке сообщения";
            case "no source" -> "нет источника значения";
            case "the value is too far from where it is set" -> "значение задаётся слишком далеко от отправки";
            case "the value depends on a branch" -> "значение зависит от ветвления";
            case "not a string constant" -> "не строковая константа";
            case "uninitialized local variable" -> "неинициализированная локальная переменная";
            case "not an object value" -> "не объектное значение";
            case "dynamic call" -> "динамический вызов";
            case "a new object" -> "новый объект";
            case "a computed value" -> "вычисляемое значение";
            default -> reason;
        };
    }

    private static String simpleOwner(String internalName) {
        String name = internalName.substring(internalName.lastIndexOf('/') + 1);
        return name.substring(name.lastIndexOf('$') + 1);
    }
}
