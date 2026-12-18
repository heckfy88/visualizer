package com.demo.integrationmap.model;

/** Problems the library reports about its own scan. */
public enum WarningCode {
    UNRESOLVED_TOPIC(Severity.WARN),
    UNRESOLVED_URL(Severity.WARN),
    ANNOTATION_MISMATCH(Severity.WARN),
    UNKNOWN_PAYLOAD(Severity.INFO),
    TRIGGERS_INCOMPLETE(Severity.INFO),
    SCAN_FAILED(Severity.ERROR);

    private final Severity severity;

    WarningCode(Severity severity) {
        this.severity = severity;
    }

    public Severity severity() {
        return severity;
    }
}
