package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.model.ClientInfo;
import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.KafkaInfo;
import com.demo.integrationmap.model.Operation;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.Param;
import com.demo.integrationmap.model.ScheduleInfo;
import com.demo.integrationmap.model.TypeRef;
import com.demo.integrationmap.model.Warning;
import com.demo.integrationmap.server.api.ChannelsNode;
import com.demo.integrationmap.server.api.Contract;
import com.demo.integrationmap.server.api.ContractFinding;
import com.demo.integrationmap.server.api.Counts;
import com.demo.integrationmap.server.api.Coverage;
import com.demo.integrationmap.server.api.ExternalNode;
import com.demo.integrationmap.server.api.FieldRef;
import com.demo.integrationmap.server.api.GhostNode;
import com.demo.integrationmap.server.api.GraphResponse;
import com.demo.integrationmap.server.api.Issue;
import com.demo.integrationmap.server.api.Link;
import com.demo.integrationmap.server.api.OperationNode;
import com.demo.integrationmap.server.api.Preset;
import com.demo.integrationmap.server.api.PresetEntry;
import com.demo.integrationmap.server.api.ServiceNode;
import com.demo.integrationmap.server.api.Stats;
import com.demo.integrationmap.server.api.TopicNode;
import com.demo.integrationmap.server.collect.ServiceState;
import com.demo.integrationmap.server.collect.ServiceStatus;
import com.demo.integrationmap.server.config.MapProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.util.AntPathMatcher;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Joins the descriptors of all services into one graph: REST calls are matched to endpoints (by host or
 * Feign name, then by path), Kafka producers to consumers through topics. Then it checks contracts, finds
 * sensitive data, hubs and problems. A pure function of its inputs, so it is easy to test.
 */
public final class GraphBuilder {

    public static final String CHANNELS = "channels";
    private static final DateTimeFormatter SEEN = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm z").withZone(ZoneId.systemDefault());
    private static final AntPathMatcher ANT = new AntPathMatcher();

    private final MapProperties properties;
    private final List<ServiceState> states;
    private final Instant now;
    private final DataSource source;
    private final List<Pattern> sensitivePatterns = new ArrayList<>();

    private final Map<String, ServiceState> stateByName = new LinkedHashMap<>();
    private final Map<String, OpWork> ops = new LinkedHashMap<>();
    private final Map<String, LinkWork> links = new LinkedHashMap<>();
    private final Map<String, TopicWork> topics = new TreeMap<>();
    private final Map<String, NodeWork> externals = new LinkedHashMap<>();
    private final Map<String, NodeWork> ghosts = new LinkedHashMap<>();
    private final List<Issue> issues = new ArrayList<>();
    private final Map<String, Integer> issueIds = new HashMap<>();

    /** Mutable operation while building. */
    private static final class OpWork {
        String id;
        String service;
        Operation op;
        String label;
        String audience;
        boolean technical;
        String callPath;
        String callUrl;
        final List<String> links = new ArrayList<>();
        final List<String> issues = new ArrayList<>();
    }

    private static final class LinkWork {
        String id;
        String type;
        String from;
        String to;
        String fromService;
        String toService;
        String writer;
        String reader;
        String topic;
        String external;
        String ghost;
        String label;
        String status = "OK";
        String audience = "INTERNAL";
        boolean technical;
        String description;
        Contract contract = new Contract("NOT_CHECKED", null, List.of());
        List<FieldRef> sensitive = List.of();
        List<FieldRef> fields = List.of();
        final List<String> issues = new ArrayList<>();
    }

    private static final class TopicWork {
        String name;
        final Set<String> producers = new LinkedHashSet<>();
        final Set<String> consumers = new LinkedHashSet<>();
        final List<String> links = new ArrayList<>();
        final List<String> issues = new ArrayList<>();
    }

    private static final class NodeWork {
        String id;
        String type;
        String name;
        String host;
        String url;
        String service;
        String detail;
        final Set<String> callers = new LinkedHashSet<>();
        final Set<String> services = new LinkedHashSet<>();
        final List<String> links = new ArrayList<>();
        final List<String> issues = new ArrayList<>();
    }

    private GraphBuilder(MapProperties properties, List<ServiceState> states, Instant now, DataSource source) {
        this.properties = properties;
        this.states = states;
        this.now = now;
        this.source = source == null ? DataSource.LIVE : source;
        for (String regex : properties.getSensitiveFieldPatterns()) {
            try {
                sensitivePatterns.add(Pattern.compile(regex));
            } catch (PatternSyntaxException ignored) {
                // an invalid pattern is skipped
            }
        }
    }

    public static MapGraph build(MapProperties properties, List<ServiceState> states, Instant now) {
        return build(properties, states, now, DataSource.LIVE);
    }

    public static MapGraph build(MapProperties properties, List<ServiceState> states, Instant now, DataSource source) {
        return new GraphBuilder(properties, states, now, source).build();
    }

    private MapGraph build() {
        for (ServiceState state : states) {
            stateByName.put(state.name(), state);
        }
        collectOperations();
        linkRest();
        linkKafka();
        libraryIssues();
        noKnownCallerIssues();
        unreachableIssues();
        return new MapGraph(response());
    }

    // ------------------------------------------------------------------------------------------ operations

    private void collectOperations() {
        for (ServiceState state : states) {
            Descriptor descriptor = state.descriptor();
            if (descriptor == null) {
                continue;
            }
            String contextPath = descriptor.service() == null ? "" : nullToEmpty(descriptor.service().contextPath());
            for (Operation op : descriptor.operations()) {
                if (op.id() == null || op.kind() == null) {
                    continue;
                }
                OpWork work = new OpWork();
                work.id = opId(state.name(), op.id());
                work.service = state.name();
                work.op = op;
                if (op.kind() == OperationKind.REST_IN && op.http() != null) {
                    String path = op.http().path();
                    work.audience = matchesAny(properties.getUiPathPatterns(), path, contextPath) ? "UI" : "INTERNAL";
                    work.technical = op.markedTechnical() || matchesAny(properties.getTechnicalPathPatterns(), path, contextPath);
                } else {
                    work.technical = op.markedTechnical();
                }
                if (op.kind() == OperationKind.REST_OUT && op.http() != null) {
                    ClientInfo client = op.client();
                    String url = client == null ? null : client.url();
                    boolean resolved = url != null && !url.contains("${");
                    work.callPath = Paths.join(resolved ? Hosts.path(url) : "", client == null ? "" : client.path(),
                            op.http().path());
                    work.callUrl = resolved ? Hosts.origin(url) + work.callPath : null;
                }
                work.label = label(op, work);
                ops.put(work.id, work);
            }
        }
    }

    private static String label(Operation op, OpWork work) {
        switch (op.kind()) {
            case REST_IN:
                return op.http() == null ? op.id() : op.http().method() + " " + op.http().path();
            case REST_OUT:
                return op.http() == null ? op.id() : op.http().method() + " " + work.callPath;
            case KAFKA_IN: {
                KafkaInfo kafka = op.kafka();
                if (kafka == null) {
                    return "слушатель";
                }
                List<String> topics = kafka.topics() == null ? List.of() : kafka.topics();
                if (topics.isEmpty() && kafka.topicPattern() != null) {
                    return "по шаблону " + kafka.topicPattern();
                }
                return "из " + String.join(", ", topics);
            }
            case KAFKA_OUT:
                return op.kafka() != null && op.kafka().topic() != null ? "в " + op.kafka().topic() : "в (топик не определён)";
            case SCHEDULED:
                return scheduleLabel(op.schedule());
            default:
                return op.id();
        }
    }

    public static String scheduleLabel(ScheduleInfo schedule) {
        if (schedule == null) {
            return "по расписанию";
        }
        if (schedule.cron() != null) {
            return "cron " + schedule.cron();
        }
        if (schedule.fixedDelay() != null) {
            return "раз в " + humanDuration(schedule.fixedDelay());
        }
        if (schedule.fixedRate() != null) {
            return "раз в " + humanDuration(schedule.fixedRate()) + " (фиксированная частота)";
        }
        return "по расписанию";
    }

    /** {@code PT1H30M} or milliseconds → {@code 1 ч 30 мин}; anything else as is. */
    static String humanDuration(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        Duration duration;
        try {
            String v = value.trim();
            duration = v.startsWith("P") || v.startsWith("p") ? Duration.parse(v) : Duration.ofMillis(Long.parseLong(v));
        } catch (RuntimeException e) {
            return value;
        }
        if (duration.isZero() || duration.isNegative()) {
            return value;
        }
        List<String> parts = new ArrayList<>();
        if (duration.toHours() > 0) {
            parts.add(duration.toHours() + " ч");
        }
        if (duration.toMinutesPart() > 0) {
            parts.add(duration.toMinutesPart() + " мин");
        }
        if (duration.toSecondsPart() > 0) {
            parts.add(duration.toSecondsPart() + " с");
        }
        if (duration.toMillisPart() > 0) {
            parts.add(duration.toMillisPart() + " мс");
        }
        return String.join(" ", parts);
    }

    private static boolean matchesAny(List<String> patterns, String path, String contextPath) {
        if (path == null) {
            return false;
        }
        String withoutContext = !contextPath.isEmpty() && path.startsWith(contextPath) ? path.substring(contextPath.length()) : path;
        for (String pattern : patterns) {
            if (ANT.match(pattern, path) || ANT.match(pattern, withoutContext)) {
                return true;
            }
        }
        return false;
    }

    public static String opId(String service, String operationId) {
        return service + "|" + operationId;
    }

    // ------------------------------------------------------------------------------------------ REST

    private void linkRest() {
        for (OpWork caller : new ArrayList<>(ops.values())) {
            if (caller.op.kind() != OperationKind.REST_OUT || caller.op.http() == null) {
                continue;
            }
            ClientInfo client = caller.op.client();
            String url = client == null ? null : client.url();
            String method = caller.op.http().method();
            if (url != null && url.contains("${")) {
                NodeWork ghost = ghost("ghost:url:" + url, "UNRESOLVED_URL", url, null,
                        "В URL клиента плейсхолдер без значения" + (client.urlSource() != null ? " (" + client.urlSource() + ")" : ""));
                LinkWork link = restLink(caller, ghost.id);
                link.ghost = ghost.id;
                link.status = "UNRESOLVED";
                link.label = method + " " + caller.callPath;
                ghost.callers.add(caller.id);
                ghost.links.add(link.id);
                carry(link, caller, null);
                continue;
            }
            String target = matchService(url, client == null ? null : client.name(), client == null ? null : client.contextId());
            if (target == null) {
                String host = url == null ? null : Hosts.host(url);
                String key = host != null ? "ext:" + host : "ext:name:" + (client == null ? caller.id : client.name());
                NodeWork external = externals.computeIfAbsent(key, k -> {
                    NodeWork n = new NodeWork();
                    n.id = k;
                    n.type = "EXTERNAL";
                    n.name = client == null || client.name() == null ? host : client.name();
                    n.host = host;
                    n.url = url == null ? null : Hosts.origin(url);
                    return n;
                });
                external.callers.add(caller.id);
                external.services.add(caller.service);
                LinkWork link = restLink(caller, external.id);
                link.external = external.id;
                link.status = "EXTERNAL";
                link.audience = "EXTERNAL";
                link.label = method + " " + caller.callPath;
                external.links.add(link.id);
                carry(link, caller, null);
                List<FieldRef> leaked = link.sensitive.stream()
                        .filter(f -> f.part().equals("REQUEST") || f.part().equals("PARAM")).toList();
                if (!leaked.isEmpty()) {
                    String fields = String.join(", ", leaked.stream().map(FieldRef::path).distinct().toList());
                    issue("SENSITIVE_TO_EXTERNAL", "WARN",
                            caller.service + " отправляет чувствительные данные во внешнюю систему " + external.name
                                    + " (" + method + " " + caller.callPath + "): " + fields + ".",
                            "SERVER", caller.service, List.of(link.id, caller.id, external.id), null,
                            "Проверьте, что такая передача разрешена и минимальна: отправляйте только то, что действительно нужно внешней системе.");
                }
                continue;
            }
            link(caller, target, method);
        }
    }

    private void link(OpWork caller, String target, String method) {
        ServiceState targetState = stateByName.get(target);
        if (targetState == null || targetState.descriptor() == null) {
            LinkWork link = restLink(caller, "svc:" + target);
            link.toService = target;
            link.label = method + " " + caller.callPath;
            link.contract = new Contract("NOT_CHECKED", null, List.of());
            carry(link, caller, null);
            return;
        }
        String called = Paths.normalize(caller.callPath);
        OpWork best = null;
        int bestScore = -1;
        for (OpWork candidate : ops.values()) {
            if (!candidate.service.equals(target) || candidate.op.kind() != OperationKind.REST_IN || candidate.op.http() == null) {
                continue;
            }
            if (!Paths.methodsMatch(method, candidate.op.http().method())) {
                continue;
            }
            int score = Paths.score(called, Paths.normalize(candidate.op.http().path()));
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        if (best == null) {
            String key = target + "|" + method + " " + caller.callPath;
            NodeWork ghost = ghost("ghost:endpoint:" + key, "MISSING_ENDPOINT", method + " " + caller.callPath, target,
                    "У " + target + " нет эндпоинта " + method + " " + caller.callPath);
            ghost.callers.add(caller.id);
            ghost.services.add(caller.service);
            LinkWork link = restLink(caller, ghost.id);
            link.ghost = ghost.id;
            link.toService = target;
            link.status = "BROKEN";
            link.label = method + " " + caller.callPath;
            ghost.links.add(link.id);
            carry(link, caller, null);
            Issue issue = issue("ENDPOINT_NOT_FOUND", "ERROR",
                    caller.service + " вызывает " + method + " " + caller.callPath + " у " + target
                            + ", но такого эндпоинта у " + target + " нет.",
                    "SERVER", caller.service, List.of(link.id, caller.id, ghost.id), caller.op.handler(),
                    "Исправьте путь в Feign-клиенте или добавьте эндпоинт в " + target + ".");
            ghost.issues.add(issue.id());
            return;
        }
        LinkWork link = restLink(caller, best.id);
        link.reader = best.id;
        link.toService = target;
        link.technical = best.technical;
        link.label = method + " " + best.op.http().path();
        if (link.description == null) {
            link.description = best.op.description();
        }
        best.links.add(link.id);
        carry(link, caller, best);
        checkRestContract(link, caller, best);
    }

    private LinkWork restLink(OpWork caller, String to) {
        LinkWork link = new LinkWork();
        link.id = uniqueLinkId("rest:" + caller.id + "->" + to);
        link.type = "REST";
        link.from = caller.id;
        link.to = to;
        link.fromService = caller.service;
        link.writer = caller.id;
        link.description = caller.op.description();
        links.put(link.id, link);
        caller.links.add(link.id);
        return link;
    }

    /** Fields and sensitive fields a REST link carries: request and params from the caller, response from the writer. */
    private void carry(LinkWork link, OpWork caller, OpWork callee) {
        List<FieldRef> fields = new ArrayList<>();
        SchemaSide request = side(caller, caller.op.request());
        for (String path : request.fieldPaths()) {
            fields.add(new FieldRef("REQUEST", path));
        }
        if (caller.op.params() != null) {
            for (Param param : caller.op.params()) {
                fields.add(new FieldRef("PARAM", param.name()));
            }
        }
        SchemaSide response = callee != null ? side(callee, callee.op.response()) : side(caller, caller.op.response());
        for (String path : response.fieldPaths()) {
            fields.add(new FieldRef("RESPONSE", path));
        }
        link.fields = fields;
        link.sensitive = fields.stream().filter(f -> isSensitive(f.path())).toList();
    }

    private void checkRestContract(LinkWork link, OpWork caller, OpWork callee) {
        ContractChecker.Result request = ContractChecker.compare("REQUEST",
                side(caller, caller.op.request()), side(callee, callee.op.request()), true);
        ContractChecker.Result response = ContractChecker.compare("RESPONSE",
                side(callee, callee.op.response()), side(caller, caller.op.response()), false);
        applyContract(link, List.of(request, response), caller, callee);
    }

    private void applyContract(LinkWork link, List<ContractChecker.Result> results, OpWork writer, OpWork reader) {
        List<ContractFinding> findings = new ArrayList<>();
        boolean unknown = false;
        for (ContractChecker.Result result : results) {
            findings.addAll(result.findings());
            unknown |= result.status() == ContractChecker.Status.UNKNOWN;
        }
        if (findings.isEmpty()) {
            link.contract = new Contract(unknown ? "UNKNOWN" : "OK", null, List.of());
            return;
        }
        String severity = findings.stream().anyMatch(f -> f.severity().equals("ERROR")) ? "ERROR" : "WARN";
        link.contract = new Contract("MISMATCH", severity, findings);
        link.status = "MISMATCH";
        ContractFinding first = findings.stream().filter(f -> f.severity().equals(severity)).findFirst().orElse(findings.get(0));
        String what = link.type.equals("REST") ? link.label + " (" + link.fromService + " → " + link.toService + ")"
                : link.topic + " (" + link.fromService + " → " + link.toService + ")";
        String message = "Связь " + what + ", " + partPhrase(first.part()) + ": " + first.message()
                + (findings.size() > 1 ? " (и ещё " + (findings.size() - 1) + ")" : "");
        issue("CONTRACT_MISMATCH", severity, message, "SERVER", link.fromService,
                List.of(link.id, writer.id, reader.id), null,
                "Согласуйте DTO на обеих сторонах; сравнение по полям — в боковой панели.");
    }

    /**
     * The service a call goes to: the url host against each service's url host, name, or first DNS label
     * (ports ignored); without a url, or when the host matches nothing, the Feign name.
     */
    private String matchService(String url, String name, String contextId) {
        if (url != null) {
            String host = Hosts.host(url);
            if (host != null) {
                String label = Hosts.firstLabel(host);
                String byName = null;
                String byHost = null;
                String byLabel = null;
                for (ServiceState state : states) {
                    String serviceHost = Hosts.host(state.config().getUrl());
                    String serviceLabel = Hosts.firstLabel(serviceHost);
                    if (host.equalsIgnoreCase(state.name())) {
                        byName = byName == null ? state.name() : byName;
                    } else if (host.equalsIgnoreCase(serviceHost)) {
                        byHost = byHost == null ? state.name() : byHost;
                    } else if (label.equalsIgnoreCase(state.name()) || (serviceLabel != null && label.equalsIgnoreCase(serviceLabel)
                            && !"localhost".equalsIgnoreCase(label))) {
                        byLabel = byLabel == null ? state.name() : byLabel;
                    }
                }
                String match = byName != null ? byName : byHost != null ? byHost : byLabel;
                if (match != null) {
                    return match;
                }
            }
        }
        for (String key : new String[]{name, contextId}) {
            if (key == null || key.isBlank()) {
                continue;
            }
            for (ServiceState state : states) {
                if (key.equalsIgnoreCase(state.name())
                        || key.equalsIgnoreCase(Hosts.firstLabel(Hosts.host(state.config().getUrl())))) {
                    return state.name();
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------ Kafka

    private void linkKafka() {
        Map<String, List<OpWork>> producers = new TreeMap<>();
        Map<String, List<OpWork>> consumers = new TreeMap<>();
        List<OpWork> patternListeners = new ArrayList<>();
        List<OpWork> unresolved = new ArrayList<>();
        for (OpWork work : ops.values()) {
            KafkaInfo kafka = work.op.kafka();
            if (kafka == null) {
                continue;
            }
            if (work.op.kind() == OperationKind.KAFKA_OUT) {
                if (kafka.topic() == null || kafka.topic().isBlank()) {
                    unresolved.add(work);
                } else {
                    producers.computeIfAbsent(kafka.topic(), k -> new ArrayList<>()).add(work);
                }
            } else if (work.op.kind() == OperationKind.KAFKA_IN) {
                if (kafka.topics() != null) {
                    for (String topic : kafka.topics()) {
                        consumers.computeIfAbsent(topic, k -> new ArrayList<>()).add(work);
                    }
                }
                if (kafka.topicPattern() != null && !kafka.topicPattern().isBlank()) {
                    patternListeners.add(work);
                }
            }
        }
        Set<String> names = new TreeSet<>(producers.keySet());
        names.addAll(consumers.keySet());
        for (OpWork listener : patternListeners) {
            Pattern pattern;
            try {
                pattern = Pattern.compile(listener.op.kafka().topicPattern());
            } catch (PatternSyntaxException e) {
                continue;
            }
            for (String name : names) {
                if (pattern.matcher(name).matches()) {
                    List<OpWork> list = consumers.computeIfAbsent(name, k -> new ArrayList<>());
                    if (!list.contains(listener)) {
                        list.add(listener);
                    }
                }
            }
        }
        for (String name : names) {
            TopicWork topic = topics.computeIfAbsent(name, k -> {
                TopicWork t = new TopicWork();
                t.name = k;
                return t;
            });
            List<OpWork> ps = producers.getOrDefault(name, List.of());
            List<OpWork> cs = consumers.getOrDefault(name, List.of());
            ps.forEach(p -> topic.producers.add(p.id));
            cs.forEach(c -> topic.consumers.add(c.id));
            String topicId = "topic:" + name;
            if (!ps.isEmpty() && !cs.isEmpty()) {
                for (OpWork producer : ps) {
                    for (OpWork consumer : cs) {
                        LinkWork link = kafkaLink(producer.id, consumer.id, name);
                        link.fromService = producer.service;
                        link.toService = consumer.service;
                        link.writer = producer.id;
                        link.reader = consumer.id;
                        link.description = producer.op.description() != null ? producer.op.description() : consumer.op.description();
                        producer.links.add(link.id);
                        consumer.links.add(link.id);
                        topic.links.add(link.id);
                        payloadFields(link, producer);
                        ContractChecker.Result result = ContractChecker.compare("PAYLOAD",
                                side(producer, producer.op.payload()), side(consumer, consumer.op.payload()), false);
                        applyContract(link, List.of(result), producer, consumer);
                    }
                }
            } else if (cs.isEmpty()) {
                for (OpWork producer : ps) {
                    LinkWork link = kafkaLink(producer.id, topicId, name);
                    link.fromService = producer.service;
                    link.writer = producer.id;
                    link.description = producer.op.description();
                    producer.links.add(link.id);
                    topic.links.add(link.id);
                    payloadFields(link, producer);
                }
                Issue issue = issue("NO_CONSUMER", "INFO",
                        "В топик " + name + " пишет " + services(ps) + ", но на карте его никто не читает.",
                        "SERVER", null, List.of(topicId), null, null);
                topic.issues.add(issue.id());
            } else {
                for (OpWork consumer : cs) {
                    LinkWork link = kafkaLink(topicId, consumer.id, name);
                    link.toService = consumer.service;
                    link.reader = consumer.id;
                    link.description = consumer.op.description();
                    consumer.links.add(link.id);
                    topic.links.add(link.id);
                    payloadFields(link, consumer);
                }
                Issue issue = issue("NO_PRODUCER", "WARN",
                        "Топик " + name + " читает " + services(cs) + ", но ни один известный сервис в него не пишет.",
                        "SERVER", null, List.of(topicId), null,
                        "Добавьте на карту сервис, который пишет в этот топик, или проверьте имя топика.");
                topic.issues.add(issue.id());
            }
        }
        for (OpWork producer : unresolved) {
            NodeWork ghost = ghost("ghost:topic:" + producer.id, "UNRESOLVED_TOPIC", "топик не определён", producer.service,
                    "Топик этой отправки вычисляется во время выполнения" + (producer.op.location() != null ? " (" + producer.op.location() + ")" : ""));
            ghost.callers.add(producer.id);
            LinkWork link = kafkaLink(producer.id, ghost.id, null);
            link.fromService = producer.service;
            link.writer = producer.id;
            link.ghost = ghost.id;
            link.status = "UNRESOLVED";
            link.label = "топик не определён";
            link.description = producer.op.description();
            producer.links.add(link.id);
            ghost.links.add(link.id);
            payloadFields(link, producer);
        }
    }

    private LinkWork kafkaLink(String from, String to, String topic) {
        LinkWork link = new LinkWork();
        link.id = uniqueLinkId("kafka:" + from + "->" + to + (topic == null ? "" : "@" + topic));
        link.type = "KAFKA";
        link.from = from;
        link.to = to;
        link.topic = topic;
        link.label = topic == null ? "топик не определён" : topic;
        links.put(link.id, link);
        return link;
    }

    private void payloadFields(LinkWork link, OpWork source) {
        List<FieldRef> fields = new ArrayList<>();
        for (String path : side(source, source.op.payload()).fieldPaths()) {
            fields.add(new FieldRef("PAYLOAD", path));
        }
        link.fields = fields;
        link.sensitive = fields.stream().filter(f -> isSensitive(f.path())).toList();
    }

    private static String partPhrase(String part) {
        return switch (part) {
            case "REQUEST" -> "в запросе";
            case "RESPONSE" -> "в ответе";
            case "PARAM" -> "в параметрах";
            case "PAYLOAD" -> "в сообщении";
            default -> "в " + part.toLowerCase(Locale.ROOT);
        };
    }

    private static String services(List<OpWork> works) {
        return String.join(", ", works.stream().map(w -> w.service).distinct().toList());
    }

    // ------------------------------------------------------------------------------------------ issues

    private void libraryIssues() {
        for (ServiceState state : states) {
            Descriptor descriptor = state.descriptor();
            if (descriptor == null) {
                continue;
            }
            for (Warning warning : descriptor.warnings()) {
                List<String> subjects = new ArrayList<>();
                String opId = warning.operation() == null ? null : opId(state.name(), warning.operation());
                if (opId != null && ops.containsKey(opId)) {
                    subjects.add(opId);
                    if ("UNRESOLVED_TOPIC".equals(warning.code()) && ghosts.containsKey("ghost:topic:" + opId)) {
                        subjects.add("ghost:topic:" + opId);
                    }
                } else {
                    subjects.add("svc:" + state.name());
                }
                String severity = warning.severity() == null ? "INFO" : warning.severity().name();
                Issue issue = issue(warning.code(), severity, warning.message(), "LIBRARY", state.name(), subjects,
                        warning.location(), hint(warning.code()));
                if (opId != null && ops.containsKey(opId)) {
                    ops.get(opId).issues.add(issue.id());
                }
                if (subjects.size() > 1 && ghosts.containsKey(subjects.get(1))) {
                    ghosts.get(subjects.get(1)).issues.add(issue.id());
                }
            }
        }
    }

    private static String hint(String code) {
        return switch (code) {
            case "UNRESOLVED_TOPIC" -> "Укажите топик через @IntegrationInfo(topic = \"...\") на методе отправки.";
            case "UNRESOLVED_URL" -> "Задайте недостающее свойство в этом окружении.";
            case "ANNOTATION_MISMATCH" -> "Исправьте или уберите topic в @IntegrationInfo: используется топик, найденный сканированием.";
            case "UNKNOWN_PAYLOAD" -> "Используйте DTO для сообщения или укажите его через @IntegrationInfo(payload = ...).";
            case "TRIGGERS_INCOMPLETE" -> "Трассировка через эту точку входа покажет все исходящие вызовы сервиса как возможные.";
            case "SCAN_FAILED" -> "Посмотрите лог сервиса: сообщения сканирования integration-map.";
            default -> null;
        };
    }

    private void noKnownCallerIssues() {
        Set<String> called = new LinkedHashSet<>();
        for (LinkWork link : links.values()) {
            if (link.type.equals("REST") && link.reader != null) {
                called.add(link.reader);
            }
        }
        for (OpWork work : ops.values()) {
            if (work.op.kind() == OperationKind.REST_IN && "INTERNAL".equals(work.audience) && !work.technical
                    && !called.contains(work.id)) {
                Issue issue = issue("NO_KNOWN_CALLER", "INFO",
                        "На карте никто не вызывает " + work.label + " у " + work.service + ".",
                        "SERVER", work.service, List.of(work.id), work.op.handler(),
                        "Возможно, его вызывают извне карты или он не используется.");
                work.issues.add(issue.id());
            }
        }
    }

    private void unreachableIssues() {
        for (ServiceState state : states) {
            if (state.status() == ServiceStatus.UP) {
                continue;
            }
            String message = state.status() == ServiceStatus.STALE
                    ? state.name() + " недоступен" + (state.lastError() != null ? " (" + state.lastError() + ")" : "")
                    + "; показаны данные от " + SEEN.format(state.lastSeen()) + "."
                    : state.name() + ": нет данных" + (state.lastError() != null ? " (" + state.lastError() + ")" : "") + ".";
            issue("SERVICE_UNREACHABLE", "WARN", message, "SERVER", state.name(), List.of("svc:" + state.name()), null,
                    source.snapshot()
                            ? "Выгрузите дескриптор сервиса в папку снимка командой export (или curl) и нажмите «Обновить»."
                            : "Проверьте, что стартер в сервисе включён (integration-map.enabled=true или профиль сервиса"
                            + " подходит под integration-map.enabled-profiles) и эндпоинт integrations открыт"
                            + " (management.endpoints.web.exposure.include).");
        }
    }

    private Issue issue(String code, String severity, String message, String source, String service,
                        List<String> subjects, String location, String hint) {
        String base = code + ":" + (subjects.isEmpty() ? "?" : subjects.get(0));
        int count = issueIds.merge(base, 1, Integer::sum);
        String id = count == 1 ? base : base + "~" + count;
        Issue issue = new Issue(id, code, severity, message, source, service, List.copyOf(subjects), location, hint);
        issues.add(issue);
        for (String subject : subjects) {
            LinkWork link = links.get(subject);
            if (link != null) {
                link.issues.add(id);
            }
            OpWork op = ops.get(subject);
            if (op != null && !op.issues.contains(id)) {
                op.issues.add(id);
            }
        }
        return issue;
    }

    // ------------------------------------------------------------------------------------------ helpers

    private SchemaSide side(OpWork work, TypeRef ref) {
        ServiceState state = stateByName.get(work.service);
        Map<String, JsonNode> schemas = state == null || state.descriptor() == null ? Map.of() : state.descriptor().schemas();
        return new SchemaSide(work.service, schemas, ref);
    }

    private boolean isSensitive(String path) {
        String name = path;
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            name = name.substring(dot + 1);
        }
        name = name.replace("[]", "");
        for (Pattern pattern : sensitivePatterns) {
            if (pattern.matcher(name).find()) {
                return true;
            }
        }
        return false;
    }

    private NodeWork ghost(String id, String type, String label, String service, String detail) {
        return ghosts.computeIfAbsent(id, k -> {
            NodeWork n = new NodeWork();
            n.id = k;
            n.type = type;
            n.name = label;
            n.service = service;
            n.detail = detail;
            return n;
        });
    }

    private String uniqueLinkId(String base) {
        String id = base;
        int n = 2;
        while (links.containsKey(id)) {
            id = base + "~" + n++;
        }
        return id;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    // ------------------------------------------------------------------------------------------ response

    private GraphResponse response() {
        Map<String, Set<String>> callers = new HashMap<>();
        Map<String, Set<String>> callees = new HashMap<>();
        for (LinkWork link : links.values()) {
            if (link.fromService != null && link.toService != null && !link.fromService.equals(link.toService)) {
                callees.computeIfAbsent(link.fromService, k -> new TreeSet<>()).add(link.toService);
                if (link.type.equals("REST")) {
                    callers.computeIfAbsent(link.toService, k -> new TreeSet<>()).add(link.fromService);
                }
            }
        }
        Map<String, Map<String, Integer>> issueCounts = new HashMap<>();
        for (Issue issue : issues) {
            if (issue.service() != null) {
                issueCounts.computeIfAbsent(issue.service(), k -> severityMap()).merge(issue.severity(), 1, Integer::sum);
            }
        }

        List<ServiceNode> services = new ArrayList<>();
        List<OperationNode> operations = new ArrayList<>();
        Map<String, Map<String, JsonNode>> schemas = new LinkedHashMap<>();
        List<String> channelEndpoints = new ArrayList<>();
        for (ServiceState state : states) {
            Descriptor descriptor = state.descriptor();
            List<OpWork> serviceOps = ops.values().stream().filter(o -> o.service.equals(state.name()))
                    .sorted(Comparator.comparing((OpWork o) -> o.op.kind().ordinal()).thenComparing(o -> o.id)).toList();
            int restIn = 0, restOut = 0, kafkaIn = 0, kafkaOut = 0, scheduled = 0;
            List<String> undescribed = new ArrayList<>();
            for (OpWork work : serviceOps) {
                switch (work.op.kind()) {
                    case REST_IN -> restIn++;
                    case REST_OUT -> restOut++;
                    case KAFKA_IN -> kafkaIn++;
                    case KAFKA_OUT -> kafkaOut++;
                    case SCHEDULED -> scheduled++;
                }
                if (!work.op.hasDescription()) {
                    undescribed.add(work.id);
                }
                if (work.op.kind() == OperationKind.REST_IN && "UI".equals(work.audience) && !work.technical) {
                    channelEndpoints.add(work.id);
                }
                operations.add(operationNode(work));
            }
            boolean outgoing = restOut + kafkaOut > 0;
            Set<String> serviceCallers = callers.getOrDefault(state.name(), Set.of());
            boolean hub = descriptor != null && !outgoing && serviceCallers.size() >= properties.getHubMinCallers();
            String reported = descriptor != null && descriptor.service() != null ? descriptor.service().name() : null;
            String publicUrl = state.config().getPublicUrl();
            services.add(new ServiceNode(
                    "svc:" + state.name(), state.name(),
                    reported != null && !reported.equals(state.name()) ? reported : null,
                    descriptor != null && descriptor.service() != null ? descriptor.service().team() : null,
                    descriptor != null && descriptor.service() != null ? descriptor.service().description() : null,
                    state.status().name(),
                    state.lastSeen() == null ? null : state.lastSeen().toString(),
                    state.staleSince() == null ? null : state.staleSince().toString(),
                    state.status() == ServiceStatus.UP ? null : state.lastError(),
                    hub, List.copyOf(serviceCallers), List.copyOf(callees.getOrDefault(state.name(), Set.of())),
                    publicUrl, publicUrl == null || publicUrl.isBlank() ? null : publicUrl.replaceAll("/+$", "") + "/swagger-ui.html",
                    descriptor != null && descriptor.service() != null ? descriptor.service().contextPath() : null,
                    descriptor != null && descriptor.service() != null ? descriptor.service().libraryVersion() : null,
                    descriptor == null ? null : descriptor.generatedAt(),
                    serviceOps.stream().map(o -> o.id).toList(),
                    new Counts(restIn, restOut, kafkaIn, kafkaOut, scheduled),
                    issueCounts.getOrDefault(state.name(), severityMap()),
                    new Coverage(serviceOps.size() - undescribed.size(), serviceOps.size(), undescribed)));
            if (descriptor != null) {
                schemas.put(state.name(), descriptor.schemas());
            }
        }

        List<TopicNode> topicNodes = topics.values().stream().map(t -> new TopicNode("topic:" + t.name, t.name,
                List.copyOf(t.producers), List.copyOf(t.consumers), List.copyOf(t.links), List.copyOf(t.issues))).toList();
        List<ExternalNode> externalNodes = externals.values().stream().map(e -> new ExternalNode(e.id, e.name, e.host, e.url,
                List.copyOf(e.callers), List.copyOf(e.services), List.copyOf(e.links), issuesAbout(e.id, e.issues))).toList();
        List<GhostNode> ghostNodes = ghosts.values().stream().map(g -> new GhostNode(g.id, g.type, g.name, g.service, g.detail,
                List.copyOf(g.callers), List.copyOf(g.links), issuesAbout(g.id, g.issues))).toList();
        List<Link> linkList = links.values().stream()
                .sorted(Comparator.comparing((LinkWork l) -> l.type).thenComparing(l -> l.id))
                .map(l -> new Link(l.id, l.type, l.from, l.to, l.fromService, l.toService, l.writer, l.reader, l.topic,
                        l.external, l.ghost, l.label, l.status, l.audience, l.technical, l.description, l.contract,
                        l.sensitive, l.fields, List.copyOf(new LinkedHashSet<>(l.issues))))
                .toList();
        List<Issue> issueList = issues.stream()
                .sorted(Comparator.comparing((Issue i) -> severityOrder(i.severity())).thenComparing(Issue::code).thenComparing(Issue::id))
                .toList();
        GraphResponse partial = new GraphResponse(now.toString(), services, operations, topicNodes, externalNodes,
                ghostNodes, new ChannelsNode(CHANNELS, "Каналы (веб и мобильное приложение)", channelEndpoints), linkList, issueList,
                List.of(), schemas, stats(services, operations, linkList, topicNodes, externalNodes, issueList),
                source.mode(), source.snapshotTakenAt() == null ? null : source.snapshotTakenAt().toString(),
                properties.getTitle() == null || properties.getTitle().isBlank() ? null : properties.getTitle());
        List<Preset> presets = presets(new MapGraph(partial));
        return new GraphResponse(partial.generatedAt(), partial.services(), partial.operations(), partial.topics(),
                partial.externals(), partial.ghosts(), partial.channels(), partial.links(), partial.issues(), presets,
                partial.schemas(), partial.stats(), partial.mode(), partial.snapshotTakenAt(), partial.title());
    }

    private List<String> issuesAbout(String nodeId, List<String> known) {
        Set<String> result = new LinkedHashSet<>(known);
        for (Issue issue : issues) {
            if (issue.subjects().contains(nodeId)) {
                result.add(issue.id());
            }
        }
        return List.copyOf(result);
    }

    private OperationNode operationNode(OpWork work) {
        Operation op = work.op;
        List<String> triggers = op.triggers() == null ? null
                : op.triggers().stream().map(t -> opId(work.service, t)).toList();
        return new OperationNode(work.id, work.service, op.id(), op.kind().name(), work.label, op.description(),
                work.technical, work.audience, op.kind().isEntry(), op.http(), work.callPath, work.callUrl, op.client(),
                op.kafka(), op.schedule(), op.handler(), op.location(), op.params(), op.request(), op.response(),
                op.payload(), triggers, op.triggersComplete(), List.copyOf(work.links), List.copyOf(new LinkedHashSet<>(work.issues)));
    }

    private Stats stats(List<ServiceNode> services, List<OperationNode> operations, List<Link> links,
                        List<TopicNode> topics, List<ExternalNode> externals, List<Issue> issues) {
        Map<String, Integer> bySeverity = severityMap();
        Map<String, Integer> byCode = new TreeMap<>();
        for (Issue issue : issues) {
            bySeverity.merge(issue.severity(), 1, Integer::sum);
            byCode.merge(issue.code(), 1, Integer::sum);
        }
        int up = (int) services.stream().filter(s -> s.status().equals("UP")).count();
        int stale = (int) services.stream().filter(s -> s.status().equals("STALE")).count();
        int rest = (int) links.stream().filter(l -> l.type().equals("REST")).count();
        return new Stats(services.size(), up, stale, services.size() - up - stale, operations.size(), links.size(), rest,
                links.size() - rest, topics.size(), externals.size(), bySeverity, byCode);
    }

    private static Map<String, Integer> severityMap() {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("ERROR", 0);
        map.put("WARN", 0);
        map.put("INFO", 0);
        return map;
    }

    private static int severityOrder(String severity) {
        return switch (severity) {
            case "ERROR" -> 0;
            case "WARN" -> 1;
            default -> 2;
        };
    }

    // ------------------------------------------------------------------------------------------ presets

    private List<Preset> presets(MapGraph graph) {
        List<Preset> result = new ArrayList<>();
        for (MapProperties.Preset config : properties.getPresets()) {
            MapProperties.Entry entry = config.getEntry() == null ? new MapProperties.Entry() : config.getEntry();
            PresetEntry presetEntry = new PresetEntry(entry.getService(), entry.getMethod(), entry.getPath(),
                    entry.getTopic(), entry.getOperation());
            String from = null;
            String reason = null;
            if (entry.getTopic() != null && !entry.getTopic().isBlank()) {
                if (graph.topic(entry.getTopic()) != null) {
                    from = "topic:" + entry.getTopic();
                } else {
                    reason = "Топика " + entry.getTopic() + " нет на карте.";
                }
            } else if (entry.getService() == null || entry.getService().isBlank()) {
                reason = "В точке входа не указан ни сервис, ни топик.";
            } else if (!stateByName.containsKey(entry.getService())) {
                reason = "Сервиса " + entry.getService() + " нет на карте.";
            } else if (stateByName.get(entry.getService()).descriptor() == null) {
                reason = "От сервиса " + entry.getService() + " ещё нет данных.";
            } else if (entry.getOperation() != null && !entry.getOperation().isBlank()) {
                String id = opId(entry.getService(), entry.getOperation());
                if (graph.operation(id) != null) {
                    from = id;
                } else {
                    reason = "В " + entry.getService() + " нет операции " + entry.getOperation() + ".";
                }
            } else if (entry.getMethod() != null && entry.getPath() != null) {
                from = findEndpoint(graph, entry.getService(), entry.getMethod(), entry.getPath());
                if (from == null) {
                    reason = "В " + entry.getService() + " нет эндпоинта " + entry.getMethod().toUpperCase(Locale.ROOT) + " "
                            + entry.getPath() + ". Возможно, его переименовали?";
                }
            } else {
                reason = "В точке входа нужно указать method и path, operation или topic.";
            }
            result.add(new Preset(config.getId(), config.getName(), config.getDescription(), presetEntry, from,
                    from == null, reason));
        }
        return result;
    }

    private String findEndpoint(MapGraph graph, String service, String method, String path) {
        ServiceState state = stateByName.get(service);
        String contextPath = state.descriptor().service() == null ? "" : nullToEmpty(state.descriptor().service().contextPath());
        List<String> wanted = new ArrayList<>(List.of(Paths.normalize(path)));
        if (!contextPath.isEmpty()) {
            wanted.add(Paths.normalize(contextPath + "/" + path));
        }
        for (OperationNode op : graph.operationsOf(service)) {
            if (!op.kind().equals("REST_IN") || op.http() == null) {
                continue;
            }
            if (op.http().method().equalsIgnoreCase(method) && wanted.contains(Paths.normalize(op.http().path()))) {
                return op.id();
            }
        }
        return null;
    }
}
