package com.demo.integrationmap.server.collect;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;
import com.demo.integrationmap.server.GraphService;
import com.demo.integrationmap.server.config.MapProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Polls every configured service for its descriptor: at startup, every poll-interval, more often while
 * a service isn't UP, and on demand. Keeps the last good descriptor on disk so a restart doesn't lose the
 * map. A service never silently drops off: it goes STALE (last data kept) or NO_DATA (placeholder).
 */
@Component
public class DescriptorCollector {

    private static final Logger log = LoggerFactory.getLogger(DescriptorCollector.class);

    private final MapProperties properties;
    private final GraphService graphs;
    private final Map<String, ServiceState> states = new ConcurrentHashMap<>();
    private final HttpClient http;
    private final ExecutorService pollers = Executors.newVirtualThreadPerTaskExecutor();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "descriptor-poller");
        t.setDaemon(true);
        return t;
    });
    private final Object pollLock = new Object();

    public DescriptorCollector(MapProperties properties, GraphService graphs) {
        this.properties = properties;
        this.graphs = graphs;
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .executor(pollers)
                .build();
    }

    @PostConstruct
    void start() {
        for (MapProperties.Service service : properties.getServices()) {
            ServiceState state = ServiceState.initial(service);
            Optional<String> saved = readSaved(service.getName());
            if (saved.isPresent()) {
                try {
                    Descriptor descriptor = DescriptorJson.read(saved.get());
                    Instant savedAt = Files.getLastModifiedTime(savedPath(service.getName())).toInstant();
                    state = new ServiceState(service, ServiceStatus.STALE, descriptor, saved.get(), savedAt,
                            Instant.now(), "not polled yet since the server started");
                } catch (Exception e) {
                    log.warn("Ignoring the saved descriptor of {}: {}", service.getName(), e.getMessage());
                }
            }
            states.put(service.getName(), state);
        }
        graphs.rebuild(snapshot());
        long poll = Math.max(1, properties.getPollInterval().toMillis());
        long retry = Math.max(1, properties.getRetryInterval().toMillis());
        scheduler.scheduleWithFixedDelay(this::pollAllQuietly, 0, poll, TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::retryNotUp, retry, retry, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
        pollers.shutdownNow();
    }

    /** Services in configured order. */
    public List<ServiceState> snapshot() {
        List<ServiceState> result = new ArrayList<>();
        for (MapProperties.Service service : properties.getServices()) {
            ServiceState state = states.get(service.getName());
            result.add(state == null ? ServiceState.initial(service) : state);
        }
        return result;
    }

    public Optional<ServiceState> state(String name) {
        return Optional.ofNullable(states.get(name));
    }

    /** Polls every service now and rebuilds the graph. */
    public void pollAll() {
        poll(properties.getServices());
    }

    private void pollAllQuietly() {
        try {
            pollAll();
        } catch (Throwable e) {
            log.warn("Polling failed: {}", e.toString());
        }
    }

    private void retryNotUp() {
        try {
            List<MapProperties.Service> notUp = properties.getServices().stream()
                    .filter(s -> states.get(s.getName()) == null || states.get(s.getName()).status() != ServiceStatus.UP)
                    .toList();
            if (!notUp.isEmpty()) {
                poll(notUp);
            }
        } catch (Throwable e) {
            log.warn("Retry polling failed: {}", e.toString());
        }
    }

    private void poll(Collection<MapProperties.Service> services) {
        synchronized (pollLock) {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (MapProperties.Service service : services) {
                futures.add(CompletableFuture.runAsync(() -> pollOne(service), pollers));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            graphs.rebuild(snapshot());
        }
    }

    private void pollOne(MapProperties.Service service) {
        Instant now = Instant.now();
        ServiceState current = states.getOrDefault(service.getName(), ServiceState.initial(service));
        ServiceState next;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(service.effectiveDescriptorUrl()))
                    .timeout(properties.getReadTimeout())
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 200) {
                Descriptor descriptor = DescriptorJson.read(response.body());
                next = current.up(descriptor, response.body(), now);
                save(service.getName(), response.body());
            } else if (response.statusCode() == 503) {
                next = current.failed("the service is still scanning itself (503)", now);
            } else {
                next = current.failed("HTTP " + response.statusCode() + " from " + service.effectiveDescriptorUrl(), now);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            next = current.failed("interrupted", now);
        } catch (Exception e) {
            next = current.failed(describe(e), now);
        }
        if (current.status() != next.status()) {
            log.info("{} is now {}{}", service.getName(), next.status(),
                    next.lastError() == null ? "" : " (" + next.lastError() + ")");
        }
        states.put(service.getName(), next);
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        if (e instanceof java.net.http.HttpTimeoutException) {
            return "timed out";
        }
        if (e instanceof java.net.ConnectException) {
            return "connection refused or host unreachable";
        }
        return e.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    private Path savedPath(String name) {
        return Path.of(properties.getDataDir(), "descriptors", name.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
    }

    private Optional<String> readSaved(String name) {
        Path path = savedPath(name);
        try {
            return Files.isRegularFile(path) ? Optional.of(Files.readString(path)) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private void save(String name, String json) {
        Path path = savedPath(name);
        try {
            Files.createDirectories(path.getParent());
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, json);
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warn("Could not save the descriptor of {} to {}: {}", name, path, e.getMessage());
        }
    }
}
