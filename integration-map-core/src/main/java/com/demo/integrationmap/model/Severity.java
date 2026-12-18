package com.demo.integrationmap.model;

public enum Severity {
    ERROR, WARN, INFO;

    public boolean atLeast(Severity other) {
        return ordinal() <= other.ordinal();
    }
}
