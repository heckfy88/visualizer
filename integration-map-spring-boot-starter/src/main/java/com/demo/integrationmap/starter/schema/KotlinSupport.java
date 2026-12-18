package com.demo.integrationmap.starter.schema;

import io.swagger.v3.oas.models.media.Schema;
import kotlin.jvm.JvmClassMappingKt;
import kotlin.reflect.KClass;
import kotlin.reflect.KProperty1;
import kotlin.reflect.full.KClasses;
import org.springframework.util.ClassUtils;

import java.lang.annotation.Annotation;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Kotlin classes: non-null properties are required. Only used when kotlin-reflect is on the classpath.
 */
final class KotlinSupport {

    private static final Class<? extends Annotation> METADATA = metadata();
    private static final boolean REFLECT = ClassUtils.isPresent("kotlin.reflect.full.KClasses", KotlinSupport.class.getClassLoader());

    private KotlinSupport() {
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Annotation> metadata() {
        try {
            return (Class<? extends Annotation>) Class.forName("kotlin.Metadata", false, KotlinSupport.class.getClassLoader());
        } catch (Throwable e) {
            return null;
        }
    }

    static void markNonNullRequired(String modelName, Schema<?> schema, ClassLoader classLoader) {
        if (METADATA == null || !REFLECT || schema == null || schema.getProperties() == null) {
            return;
        }
        Class<?> type;
        try {
            type = ClassUtils.forName(modelName, classLoader);
        } catch (Throwable e) {
            return;
        }
        if (!type.isAnnotationPresent(METADATA)) {
            return;
        }
        List<String> required = schema.getRequired();
        for (String property : Reflect.nonNullProperties(type)) {
            if (schema.getProperties().containsKey(property) && (required == null || !required.contains(property))) {
                schema.addRequiredItem(property);
                required = schema.getRequired();
            }
        }
    }

    /** Touches kotlin-reflect; loaded only when it is present. */
    private static final class Reflect {
        @SuppressWarnings({"rawtypes", "unchecked"})
        static Set<String> nonNullProperties(Class<?> type) {
            Set<String> result = new LinkedHashSet<>();
            KClass kotlinClass = JvmClassMappingKt.getKotlinClass(type);
            for (Object member : KClasses.getMemberProperties(kotlinClass)) {
                KProperty1 property = (KProperty1) member;
                if (!property.getReturnType().isMarkedNullable()) {
                    result.add(property.getName());
                }
            }
            return result;
        }
    }
}
