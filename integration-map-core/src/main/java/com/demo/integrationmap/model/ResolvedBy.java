package com.demo.integrationmap.model;

/** How the topic of a Kafka send was found. */
public enum ResolvedBy {
    /** A string constant, including compile-time constants and Kotlin {@code const val}. */
    CONSTANT,
    /** A field of a live bean, e.g. a {@code @Value} field or a constructor-injected value. */
    BEAN_FIELD,
    /** A getter (or getter chain) on a {@code @ConfigurationProperties} bean. */
    CONFIG_PROPERTIES,
    /** A {@code static final} field that is not a compile-time constant, read by reflection. */
    STATIC_FIELD,
    /** Declared with {@code @IntegrationInfo(topic = ...)}. */
    ANNOTATION,
    /** Not known. A warning explains why. */
    UNRESOLVED
}
