package com.demo.integrationmap.server;

import com.demo.integrationmap.server.api.TraceResponse;
import com.demo.integrationmap.server.collect.ServiceState;
import com.demo.integrationmap.server.config.MapProperties;
import com.demo.integrationmap.server.graph.GraphBuilder;
import com.demo.integrationmap.server.graph.MapGraph;
import com.demo.integrationmap.server.trace.TraceEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Holds the current graph; rebuilt after every poll. */
@Service
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    private final MapProperties properties;
    private final AtomicReference<MapGraph> current = new AtomicReference<>();

    public GraphService(MapProperties properties) {
        this.properties = properties;
        this.current.set(GraphBuilder.build(properties, List.of(), Instant.now()));
    }

    public void rebuild(List<ServiceState> states) {
        try {
            current.set(GraphBuilder.build(properties, states, Instant.now()));
        } catch (RuntimeException e) {
            log.error("Building the graph failed; keeping the previous one", e);
        }
    }

    public MapGraph graph() {
        return current.get();
    }

    public TraceResponse trace(String from) {
        return TraceEngine.trace(graph(), from);
    }
}
