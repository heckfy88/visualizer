package com.demo.integrationmap.starter.kafka;

import com.demo.integrationmap.bytecode.FieldOrigins;
import com.demo.integrationmap.bytecode.ValueExpr;
import com.demo.integrationmap.model.ResolvedBy;
import com.demo.integrationmap.starter.ScanContext;
import org.objectweb.asm.Type;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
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
            return Resolution.unresolved("the topic could not be read: " + e);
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
            return Resolution.unresolved("The topic comes from a method parameter.");
        }
        if (expr instanceof ValueExpr.Unknown unknown) {
            String reason = unknown.reason();
            if ("string concatenation".equals(reason)) {
                return Resolution.unresolved("The topic is built at runtime (string concatenation).");
            }
            return Resolution.unresolved("The topic can't be read from code: " + reason + ".");
        }
        return Resolution.unresolved("The topic comes from " + describe(expr) + ".");
    }

    private Resolution staticField(ValueExpr.Field field) throws ClassNotFoundException, IllegalAccessException {
        Class<?> type = ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader());
        Field f = ReflectionUtils.findField(type, field.name());
        if (f == null || !Modifier.isStatic(f.getModifiers())) {
            return Resolution.unresolved("Static field " + field.name() + " was not found.");
        }
        ReflectionUtils.makeAccessible(f);
        Object value = f.get(null);
        if (value instanceof String s) {
            return new Resolution(s, ResolvedBy.STATIC_FIELD, null, null);
        }
        return Resolution.unresolved("Static field " + type.getSimpleName() + "." + field.name() + " is not a String.");
    }

    private Resolution beanField(Class<?> owner, String fieldOwner, String fieldName) throws ClassNotFoundException, IllegalAccessException {
        Object bean = liveBean(owner);
        if (bean == null) {
            return Resolution.unresolved("The topic is a field of " + owner.getSimpleName() + ", which is not a singleton bean.");
        }
        Class<?> declaring = ClassUtils.forName(fieldOwner.replace('/', '.'), context.classLoader());
        Field f = ReflectionUtils.findField(declaring, fieldName);
        if (f == null) {
            return Resolution.unresolved("Field " + fieldName + " was not found.");
        }
        ReflectionUtils.makeAccessible(f);
        Object value = f.get(bean);
        if (value instanceof String s) {
            return new Resolution(s, ResolvedBy.BEAN_FIELD, valueSource(declaring, f), null);
        }
        return Resolution.unresolved("Field " + declaring.getSimpleName() + "." + fieldName + " is "
                + (value == null ? "null" : "not a String") + " at runtime.");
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
            target = liveBean(classOf(self));
        } else if (root instanceof ValueExpr.Field field && field.target() instanceof ValueExpr.This self) {
            owner = classOf(self);
            Object bean = liveBean(owner);
            if (bean == null) {
                return Resolution.unresolved("The topic comes from " + owner.getSimpleName() + ", which is not a singleton bean.");
            }
            Field f = ReflectionUtils.findField(ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader()), field.name());
            if (f == null) {
                return Resolution.unresolved("Field " + field.name() + " was not found.");
            }
            ReflectionUtils.makeAccessible(f);
            target = f.get(bean);
        } else if (root == null && !chain.isEmpty()) {
            return Resolution.unresolved("The topic comes from a static method call (" + chain.get(0).name() + ").");
        } else if (root instanceof ValueExpr.Field field && field.target() == null) {
            Class<?> type = ClassUtils.forName(field.owner().replace('/', '.'), context.classLoader());
            Field f = ReflectionUtils.findField(type, field.name());
            if (f == null) {
                return Resolution.unresolved("Field " + field.name() + " was not found.");
            }
            ReflectionUtils.makeAccessible(f);
            target = f.get(null);
        } else {
            return Resolution.unresolved("The topic comes from " + describe(call) + ".");
        }
        if (target == null) {
            return Resolution.unresolved("The object the topic is read from is null at runtime.");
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
                    return Resolution.unresolved("The topic is the result of " + simpleOwner(getter.owner()) + "." + getter.name()
                            + "(), which is not a getter on a @ConfigurationProperties bean.");
                }
                Field f = ReflectionUtils.findField(current.getClass(), field.get());
                if (f == null) {
                    return Resolution.unresolved("Field " + field.get() + " was not found.");
                }
                ReflectionUtils.makeAccessible(f);
                current = f.get(current);
            } else {
                Method method = ReflectionUtils.findMethod(current.getClass(), getter.name());
                if (method == null || method.getParameterCount() != 0) {
                    return Resolution.unresolved("Getter " + getter.name() + " was not found.");
                }
                ReflectionUtils.makeAccessible(method);
                current = method.invoke(current);
                path.append('.').append(propertyName(getter.name()));
            }
        }
        if (!(current instanceof String topic)) {
            return Resolution.unresolved("The topic getter returned " + (current == null ? "null" : "a non-String value") + ".");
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
            return "a call to " + simpleOwner(call.owner()) + "." + call.name() + "()";
        }
        if (expr instanceof ValueExpr.Field field) {
            return "field " + simpleOwner(field.owner()) + "." + field.name();
        }
        return "a value computed at runtime";
    }

    private static String simpleOwner(String internalName) {
        String name = internalName.substring(internalName.lastIndexOf('/') + 1);
        return name.substring(name.lastIndexOf('$') + 1);
    }
}
