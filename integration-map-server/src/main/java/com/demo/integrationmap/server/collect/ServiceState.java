package com.demo.integrationmap.server.collect;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.server.config.MapProperties;

import java.time.Instant;

/**
 * What the server knows about one configured service. Immutable; the collector replaces it on every poll.
 *
 * @param descriptor last good descriptor, or null
 * @param rawJson    the descriptor as received, for GET /api/descriptors/{service}
 * @param lastSeen   last successful poll
 * @param staleSince first failed poll after the last success
 */
public record ServiceState(
        MapProperties.Service config,
        ServiceStatus status,
        Descriptor descriptor,
        String rawJson,
        Instant lastSeen,
        Instant staleSince,
        String lastError) {

    public String name() {
        return config.getName();
    }

    public static ServiceState initial(MapProperties.Service config) {
        return new ServiceState(config, ServiceStatus.NO_DATA, null, null, null, null, "not polled yet");
    }

    public ServiceState up(Descriptor descriptor, String rawJson, Instant now) {
        return new ServiceState(config, ServiceStatus.UP, descriptor, rawJson, now, null, null);
    }

    public ServiceState failed(String error, Instant now) {
        if (descriptor == null) {
            return new ServiceState(config, ServiceStatus.NO_DATA, null, null, lastSeen, null, error);
        }
        return new ServiceState(config, ServiceStatus.STALE, descriptor, rawJson, lastSeen,
                staleSince == null ? now : staleSince, error);
    }
}
