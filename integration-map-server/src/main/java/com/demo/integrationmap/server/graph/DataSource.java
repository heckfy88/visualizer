package com.demo.integrationmap.server.graph;

import java.time.Instant;

/**
 * Where the graph's data comes from: services polled live, or a snapshot folder read offline.
 *
 * @param snapshotTakenAt offline only: the newest descriptor file in the folder
 */
public record DataSource(boolean snapshot, Instant snapshotTakenAt) {

    public static final DataSource LIVE = new DataSource(false, null);

    public static DataSource snapshot(Instant takenAt) {
        return new DataSource(true, takenAt);
    }

    public String mode() {
        return snapshot ? "SNAPSHOT" : "LIVE";
    }
}
