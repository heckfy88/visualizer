package com.demo.integrationmap.starter.support;

import com.demo.integrationmap.IntegrationInfo;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;

/** Where descriptions come from: {@code @IntegrationInfo} first, then swagger's {@code @Operation}. */
public final class Descriptions {

    private static final boolean SWAGGER_ANNOTATIONS = isPresent("io.swagger.v3.oas.annotations.Operation");

    private Descriptions() {
    }

    public static IntegrationInfo info(AnnotatedElement element) {
        return element == null ? null : AnnotatedElementUtils.findMergedAnnotation(element, IntegrationInfo.class);
    }

    /** {@code @IntegrationInfo} on the method, then on the class, then {@code @Operation} on the method. */
    public static String describe(Method method, Class<?> type) {
        IntegrationInfo onMethod = info(method);
        if (onMethod != null && !onMethod.description().isBlank()) {
            return onMethod.description();
        }
        IntegrationInfo onType = info(type);
        if (onType != null && !onType.description().isBlank()) {
            return onType.description();
        }
        return operationSummary(method);
    }

    public static boolean technical(Method method, Class<?> type) {
        IntegrationInfo onMethod = info(method);
        if (onMethod != null && onMethod.technical()) {
            return true;
        }
        IntegrationInfo onType = info(type);
        return onType != null && onType.technical();
    }

    /** {@code @Operation(summary)}, else its description. */
    public static String operationSummary(Method method) {
        if (!SWAGGER_ANNOTATIONS || method == null) {
            return null;
        }
        io.swagger.v3.oas.annotations.Operation operation =
                AnnotatedElementUtils.findMergedAnnotation(method, io.swagger.v3.oas.annotations.Operation.class);
        if (operation == null) {
            return null;
        }
        if (!operation.summary().isBlank()) {
            return operation.summary();
        }
        return operation.description().isBlank() ? null : operation.description();
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, Descriptions.class.getClassLoader());
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
