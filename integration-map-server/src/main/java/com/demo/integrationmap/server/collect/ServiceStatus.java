package com.demo.integrationmap.server.collect;

public enum ServiceStatus {
    /** The last poll returned a descriptor. */
    UP,
    /** Unreachable now; the last known descriptor is still shown. */
    STALE,
    /** Never reached, or still scanning (503): shown as a placeholder. */
    NO_DATA
}
