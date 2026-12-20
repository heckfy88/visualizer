package com.demo.integrationmap.server.trace;

import com.demo.integrationmap.server.api.Link;
import com.demo.integrationmap.server.api.OperationNode;
import com.demo.integrationmap.server.api.ServiceNode;
import com.demo.integrationmap.server.api.TopicNode;
import com.demo.integrationmap.server.api.TraceLink;
import com.demo.integrationmap.server.api.TraceNode;
import com.demo.integrationmap.server.api.TraceResponse;
import com.demo.integrationmap.server.api.TraceStep;
import com.demo.integrationmap.server.graph.GraphBuilder;
import com.demo.integrationmap.server.graph.MapGraph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Traces a business process from an entry point: a breadth-first walk over activations (operations that
 * take part), following each entry's triggers across services. Step = BFS depth; parallel branches share a
 * step. When the trace first enters a service with scheduled jobs that do something, it continues through
 * them ("continues on schedule"), which keeps chains like "save to a table, a nightly job picks it up" going.
 */
public final class TraceEngine {

    public static final int MAX_STEPS = 15;
    public static final int MAX_NODES = 300;

    private static final class Node {
        final String id;
        final String type;
        final int step;
        final String service;
        final String operation;
        final boolean hub;
        boolean truncated;

        Node(String id, String type, int step, String service, String operation, boolean hub) {
            this.id = id;
            this.type = type;
            this.step = step;
            this.service = service;
            this.operation = operation;
            this.hub = hub;
        }

        TraceNode toApi() {
            return new TraceNode(id, type, step, service, operation, hub, truncated ? Boolean.TRUE : null);
        }
    }

    private final MapGraph graph;
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Map<String, TraceLink> links = new LinkedHashMap<>();
    private final Map<String, String> parents = new HashMap<>();
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private final Set<String> enteredServices = new HashSet<>();
    private String truncatedReason;

    private TraceEngine(MapGraph graph) {
        this.graph = graph;
    }

    /**
     * @param from an operation id ({@code service|operationId}) or {@code topic:<name>}
     * @throws IllegalArgumentException when nothing matches
     */
    public static TraceResponse trace(MapGraph graph, String from) {
        return new TraceEngine(graph).run(from);
    }

    private TraceResponse run(String from) {
        String title;
        String entryService = null;
        if (from.startsWith("topic:")) {
            String name = from.substring("topic:".length());
            TopicNode topic = graph.topic(name);
            if (topic == null) {
                throw new IllegalArgumentException("Топика " + name + " нет на карте");
            }
            title = name;
            nodes.put(from, new Node(from, "TOPIC", 0, null, null, false));
            for (String consumer : topic.consumers()) {
                Node node = activate(consumer, 1, null);
                if (node != null) {
                    addLink(from, consumer, "KAFKA", node.step, null, graphLinkFor(name, consumer), name, false, false, false);
                }
            }
        } else {
            OperationNode op = graph.operation(from);
            if (op == null) {
                throw new IllegalArgumentException("Операции " + from + " нет на карте");
            }
            title = op.label();
            entryService = op.service();
            String parent = null;
            if ("REST_IN".equals(op.kind()) && "UI".equals(op.audience())) {
                nodes.put(GraphBuilder.CHANNELS, new Node(GraphBuilder.CHANNELS, "CHANNELS", 0, null, null, false));
                parent = GraphBuilder.CHANNELS;
            }
            Node entry = activate(op.id(), 1, parent);
            if (parent != null && entry != null) {
                addLink(parent, op.id(), "CHANNEL", 1, null, null, op.label(), false, false, false);
            }
        }
        while (!queue.isEmpty()) {
            expand(nodes.get(queue.poll()));
        }
        return response(from, title, entryService);
    }

    private void expand(Node node) {
        if (node == null || !"ACTIVATION".equals(node.type)) {
            return;
        }
        OperationNode op = graph.operation(node.operation);
        List<String> outgoing;
        boolean possible;
        if (op.triggers() != null && Boolean.TRUE.equals(op.triggersComplete())) {
            outgoing = op.triggers();
            possible = false;
        } else {
            outgoing = new ArrayList<>();
            for (OperationNode candidate : graph.operationsOf(op.service())) {
                if ("REST_OUT".equals(candidate.kind()) || "KAFKA_OUT".equals(candidate.kind())) {
                    outgoing.add(candidate.id());
                }
            }
            possible = true;
        }
        for (String outId : outgoing) {
            OperationNode out = graph.operation(outId);
            if (out == null) {
                continue;
            }
            for (Link link : graph.linksFrom(outId)) {
                if ("REST".equals(link.type())) {
                    followRest(node, out, link, possible);
                } else {
                    followKafka(node, out, link, possible);
                }
            }
        }
    }

    private void followRest(Node node, OperationNode out, Link link, boolean possible) {
        String target = link.to();
        if (graph.operation(target) != null) {
            Node existing = nodes.get(target);
            Node reached = existing != null ? existing : activate(target, node.step + 1, node.id);
            if (reached == null) {
                return;
            }
            boolean loop = existing != null && isAncestorOrSelf(target, node.id);
            addLink(node.id, target, "REST", reached.step, out.id(), link.id(), link.label(), possible, false, loop);
            return;
        }
        String type = target.startsWith("ext:") ? "EXTERNAL" : "GHOST";
        Node reached = nodes.get(target);
        if (reached == null) {
            if (!roomFor(node, node.step + 1)) {
                return;
            }
            reached = new Node(target, type, node.step + 1, link.toService(), null, false);
            nodes.put(target, reached);
        }
        addLink(node.id, target, "REST", reached.step, out.id(), link.id(), link.label(), possible, false, false);
    }

    private void followKafka(Node node, OperationNode out, Link link, boolean possible) {
        if (link.topic() == null) {
            Node ghost = nodes.get(link.to());
            if (ghost == null) {
                if (!roomFor(node, node.step + 1)) {
                    return;
                }
                ghost = new Node(link.to(), "GHOST", node.step + 1, out.service(), null, false);
                nodes.put(link.to(), ghost);
            }
            addLink(node.id, link.to(), "KAFKA", ghost.step, out.id(), link.id(), link.label(), possible, false, false);
            return;
        }
        String topicId = "topic:" + link.topic();
        Node topic = nodes.get(topicId);
        if (topic == null) {
            if (!roomFor(node, node.step + 1)) {
                return;
            }
            topic = new Node(topicId, "TOPIC", node.step + 1, null, null, false);
            nodes.put(topicId, topic);
        }
        addLink(node.id, topicId, "KAFKA", topic.step, out.id(), link.to().equals(topicId) ? link.id() : null,
                link.topic(), possible, false, false);
        if (link.reader() == null) {
            return;
        }
        Node existing = nodes.get(link.reader());
        Node consumer = existing != null ? existing : activate(link.reader(), node.step + 1, node.id);
        if (consumer == null) {
            return;
        }
        boolean loop = existing != null && isAncestorOrSelf(link.reader(), node.id);
        addLink(topicId, link.reader(), "KAFKA", consumer.step, out.id(), link.id(), link.topic(), possible, false, loop);
    }

    /** Adds an activation (once), and continues through scheduled jobs when this is the first visit to its service. */
    private Node activate(String operationId, int step, String parent) {
        Node existing = nodes.get(operationId);
        if (existing != null) {
            return existing;
        }
        if (!roomFor(parent == null ? null : nodes.get(parent), step)) {
            return null;
        }
        OperationNode op = graph.operation(operationId);
        if (op == null) {
            return null;
        }
        ServiceNode service = graph.service(op.service());
        Node node = new Node(operationId, "ACTIVATION", step, op.service(), operationId, service != null && service.hub());
        nodes.put(operationId, node);
        if (parent != null) {
            parents.put(operationId, parent);
        }
        queue.add(operationId);
        if (enteredServices.add(op.service())) {
            for (OperationNode job : graph.operationsOf(op.service())) {
                if (!"SCHEDULED".equals(job.kind()) || job.id().equals(operationId)
                        || job.triggers() == null || job.triggers().isEmpty()) {
                    continue;
                }
                Node jobNode = activate(job.id(), step + 1, operationId);
                if (jobNode != null) {
                    addLink(operationId, job.id(), "SCHEDULE", jobNode.step, job.id(), null,
                            GraphBuilder.scheduleLabel(job.schedule()), false, true, false);
                }
            }
        }
        return node;
    }

    private boolean roomFor(Node from, int step) {
        if (step > MAX_STEPS) {
            truncatedReason = "Остановлено после " + MAX_STEPS + " шагов.";
            if (from != null) {
                from.truncated = true;
            }
            return false;
        }
        if (nodes.size() >= MAX_NODES) {
            truncatedReason = "Остановлено на " + MAX_NODES + " узлах.";
            if (from != null) {
                from.truncated = true;
            }
            return false;
        }
        return true;
    }

    private boolean isAncestorOrSelf(String target, String nodeId) {
        String current = nodeId;
        for (int i = 0; i < MAX_NODES && current != null; i++) {
            if (current.equals(target)) {
                return true;
            }
            current = parents.get(current);
        }
        return false;
    }

    private void addLink(String from, String to, String type, int step, String via, String graphLink, String label,
                         boolean possible, boolean inferred, boolean loop) {
        String id = from + "->" + to + (via == null ? "" : "#" + via);
        TraceLink existing = links.get(id);
        if (existing != null && !(existing.possible() && !possible)) {
            return;
        }
        links.put(id, new TraceLink(id, type, from, to, step, via, graphLink, label, possible, inferred, loop));
    }

    private String graphLinkFor(String topic, String consumer) {
        TopicNode node = graph.topic(topic);
        if (node == null) {
            return null;
        }
        for (String linkId : node.links()) {
            Link link = graph.link(linkId);
            if (link != null && consumer.equals(link.reader())) {
                return linkId;
            }
        }
        return null;
    }

    private TraceResponse response(String from, String title, String entryService) {
        Map<Integer, List<String>> stepNodes = new TreeMap<>();
        Map<Integer, List<String>> stepLinks = new TreeMap<>();
        for (Node node : nodes.values()) {
            stepNodes.computeIfAbsent(node.step, k -> new ArrayList<>()).add(node.id);
        }
        for (TraceLink link : links.values()) {
            stepLinks.computeIfAbsent(link.step(), k -> new ArrayList<>()).add(link.id());
        }
        TreeMap<Integer, Boolean> all = new TreeMap<>();
        stepNodes.keySet().forEach(k -> all.put(k, true));
        stepLinks.keySet().forEach(k -> all.put(k, true));
        List<TraceStep> steps = new ArrayList<>();
        for (Integer step : all.keySet()) {
            steps.add(new TraceStep(step, stepNodes.getOrDefault(step, List.of()), stepLinks.getOrDefault(step, List.of())));
        }
        return new TraceResponse(from, title, entryService, nodes.values().stream().map(Node::toApi).toList(),
                List.copyOf(links.values()), steps, truncatedReason != null, truncatedReason);
    }
}
