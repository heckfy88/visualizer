package com.demo.integrationmap;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Optional extra information for the integration map.
 * <p>
 * Nothing needs this annotation: the scanner reads controllers, Feign clients, Kafka listeners,
 * Kafka sends and scheduled jobs on its own. Use it to add a description, to mark plumbing as
 * technical, or to fill a gap the scanner reports (for example a topic built at runtime).
 * When the scanned code and the annotation disagree, the code wins and a warning is raised.
 */
@Documented
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface IntegrationInfo {

    /** Human description of the operation. */
    String description() default "";

    /** Plumbing people can hide: admin endpoints, cache eviction, replays. */
    boolean technical() default false;

    /** Topic of the sends in this method, when the scanner can't resolve it. Placeholders allowed. */
    String topic() default "";

    /** Payload type of the sends in this method, overriding what the scanner found. */
    Class<?> payload() default void.class;
}
