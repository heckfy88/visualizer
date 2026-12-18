package com.demo.integrationmap.starter.support;

import org.springframework.core.ResolvableType;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.Temporal;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Future;

/** Type helpers shared by the collectors. */
public final class Types {

    private static final Set<String> WRAPPERS = Set.of(
            "org.springframework.http.ResponseEntity",
            "org.springframework.http.HttpEntity",
            "org.springframework.web.context.request.async.DeferredResult",
            "org.springframework.web.context.request.async.WebAsyncTask");

    private Types() {
    }

    /** Unwraps {@code ResponseEntity<T>}, {@code Optional<T>}, futures and async wrappers to T. */
    public static ResolvableType unwrapBody(ResolvableType type) {
        ResolvableType current = type;
        for (int i = 0; i < 5 && current != null; i++) {
            Class<?> raw = current.resolve();
            if (raw == null) {
                return current;
            }
            boolean wrapper = WRAPPERS.contains(raw.getName()) || Optional.class == raw
                    || CompletionStage.class.isAssignableFrom(raw) || Future.class.isAssignableFrom(raw)
                    || Callable.class.isAssignableFrom(raw);
            if (!wrapper) {
                return current;
            }
            ResolvableType inner = raw == Optional.class || WRAPPERS.contains(raw.getName())
                    ? current.getGeneric(0)
                    : current.as(CompletionStage.class.isAssignableFrom(raw) ? CompletionStage.class
                    : Future.class.isAssignableFrom(raw) ? Future.class : Callable.class).getGeneric(0);
            if (inner == ResolvableType.NONE) {
                return ResolvableType.NONE;
            }
            current = inner;
        }
        return current;
    }

    /** The Java type to describe, or null for void and wildcards nobody can describe. */
    public static Type bodyType(ResolvableType type) {
        if (type == null || type == ResolvableType.NONE) {
            return null;
        }
        Class<?> raw = type.resolve();
        if (raw == null || raw == void.class || raw == Void.class) {
            return null;
        }
        return concrete(type);
    }

    /**
     * A type without type variables: {@code E} resolved through its owner becomes the actual class, and
     * generic arguments are resolved the same way.
     */
    static Type concrete(ResolvableType type) {
        Class<?> raw = type.resolve();
        if (raw == null) {
            return null;
        }
        if (type.getType() instanceof Class<?> || raw.isArray()) {
            return raw;
        }
        ResolvableType[] generics = type.getGenerics();
        if (generics.length == 0) {
            return raw;
        }
        ResolvableType[] resolved = new ResolvableType[generics.length];
        for (int i = 0; i < generics.length; i++) {
            Type argument = concrete(generics[i]);
            if (argument == null) {
                return raw;
            }
            resolved[i] = ResolvableType.forType(argument);
        }
        return ResolvableType.forClassWithGenerics(raw, resolved).getType();
    }

    /** Nothing can be said about these payloads: String, byte[], Object, maps, JSON trees. */
    public static boolean isUnstructured(Type type) {
        if (type == null) {
            return true;
        }
        Class<?> raw = ResolvableType.forType(type).resolve();
        if (raw == null) {
            return true;
        }
        return raw == Object.class || CharSequence.class.isAssignableFrom(raw) || raw == byte[].class
                || Map.class.isAssignableFrom(raw) || raw.getName().startsWith("com.fasterxml.jackson.databind.");
    }

    /** OpenAPI type of a simple parameter. */
    public static String openApiType(Class<?> type) {
        if (type == null) {
            return "string";
        }
        if (type.isArray() || Collection.class.isAssignableFrom(type)) {
            return "array";
        }
        Class<?> t = type.isPrimitive() ? box(type) : type;
        if (t == Integer.class || t == Long.class || t == Short.class || t == Byte.class || t == BigInteger.class) {
            return "integer";
        }
        if (t == Double.class || t == Float.class || t == BigDecimal.class || Number.class.isAssignableFrom(t)) {
            return "number";
        }
        if (t == Boolean.class) {
            return "boolean";
        }
        if (CharSequence.class.isAssignableFrom(t) || t == Character.class || t.isEnum() || t == UUID.class
                || Temporal.class.isAssignableFrom(t) || Date.class.isAssignableFrom(t)) {
            return "string";
        }
        return "object";
    }

    private static Class<?> box(Class<?> primitive) {
        if (primitive == int.class) return Integer.class;
        if (primitive == long.class) return Long.class;
        if (primitive == short.class) return Short.class;
        if (primitive == byte.class) return Byte.class;
        if (primitive == double.class) return Double.class;
        if (primitive == float.class) return Float.class;
        if (primitive == boolean.class) return Boolean.class;
        if (primitive == char.class) return Character.class;
        return primitive;
    }

    /** {@code [String, int]} for a method, used in ids of overloaded methods. */
    public static List<String> simpleNames(Class<?>[] types) {
        return java.util.Arrays.stream(types).map(Class::getSimpleName).toList();
    }

    /** Normalizes a path: leading slash, no trailing slash, no doubled slashes. Empty stays empty. */
    public static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        String p = path.trim().replaceAll("/{2,}", "/");
        if (p.isEmpty() || p.equals("/")) {
            return "";
        }
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.endsWith("/") && p.length() > 1) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /** Joins path parts, normalizing slashes; returns "/" for nothing. */
    public static String joinPaths(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            sb.append(normalizePath(part));
        }
        String joined = sb.toString();
        return joined.isEmpty() ? "/" : joined;
    }
}
