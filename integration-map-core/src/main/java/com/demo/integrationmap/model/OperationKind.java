package com.demo.integrationmap.model;

/** Kinds of integration points. */
public enum OperationKind {
    /** An endpoint the service exposes. */
    REST_IN,
    /** A Feign client method the service calls. */
    REST_OUT,
    /** A Kafka listener. */
    KAFKA_IN,
    /** A place in code that sends to Kafka. */
    KAFKA_OUT,
    /** A scheduled job. */
    SCHEDULED;

    /** Entry points start work inside the service: endpoints, listeners and jobs. */
    public boolean isEntry() {
        return this == REST_IN || this == KAFKA_IN || this == SCHEDULED;
    }

    public boolean isOutgoing() {
        return this == REST_OUT || this == KAFKA_OUT;
    }
}
