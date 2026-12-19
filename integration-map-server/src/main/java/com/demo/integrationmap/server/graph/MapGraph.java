package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.server.api.GraphResponse;
import com.demo.integrationmap.server.api.Link;
import com.demo.integrationmap.server.api.OperationNode;
import com.demo.integrationmap.server.api.Preset;
import com.demo.integrationmap.server.api.ServiceNode;
import com.demo.integrationmap.server.api.TopicNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A built graph: the API response plus lookups the trace engine needs. Immutable once built.
 */
public final class MapGraph {

    private final GraphResponse response;
    private final Map<String, OperationNode> operations = new LinkedHashMap<>();
    private final Map<String, ServiceNode> services = new LinkedHashMap<>();
    private final Map<String, TopicNode> topicsByName = new LinkedHashMap<>();
    private final Map<String, List<Link>> linksByWriter = new HashMap<>();
    private final Map<String, Link> links = new LinkedHashMap<>();
    private final Map<String, Preset> presets = new LinkedHashMap<>();

    public MapGraph(GraphResponse response) {
        this.response = response;
        for (OperationNode op : response.operations()) {
            operations.put(op.id(), op);
        }
        for (ServiceNode service : response.services()) {
            services.put(service.name(), service);
        }
        for (TopicNode topic : response.topics()) {
            topicsByName.put(topic.name(), topic);
        }
        for (Link link : response.links()) {
            links.put(link.id(), link);
            if (link.writer() != null) {
                linksByWriter.computeIfAbsent(link.writer(), k -> new ArrayList<>()).add(link);
            }
        }
        for (Preset preset : response.presets()) {
            presets.put(preset.id(), preset);
        }
    }

    public GraphResponse response() {
        return response;
    }

    public OperationNode operation(String id) {
        return operations.get(id);
    }

    public ServiceNode service(String name) {
        return services.get(name);
    }

    public TopicNode topic(String name) {
        return topicsByName.get(name);
    }

    public Link link(String id) {
        return links.get(id);
    }

    /** Links whose writer is this operation (REST_OUT or KAFKA_OUT). */
    public List<Link> linksFrom(String operationId) {
        return linksByWriter.getOrDefault(operationId, List.of());
    }

    public Preset preset(String id) {
        return presets.get(id);
    }

    public List<OperationNode> operationsOf(String service) {
        ServiceNode node = services.get(service);
        if (node == null) {
            return List.of();
        }
        List<OperationNode> result = new ArrayList<>();
        for (String id : node.operations()) {
            OperationNode op = operations.get(id);
            if (op != null) {
                result.add(op);
            }
        }
        return result;
    }
}
