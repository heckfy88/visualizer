package com.demo.integrationmap.starter;

/**
 * Collects one kind of integration point. Implementations exist only when the matching library
 * (Spring MVC, OpenFeign, Spring Kafka) is on the classpath.
 */
public interface OperationCollector {

    /** Short name for logs and SCAN_FAILED warnings. */
    String name();

    void collect(ScanContext context);

    /** Runs after every collector has run and the bytecode index exists (sends, triggers). */
    default void afterBytecode(ScanContext context, BytecodeScan scan) {
    }
}
