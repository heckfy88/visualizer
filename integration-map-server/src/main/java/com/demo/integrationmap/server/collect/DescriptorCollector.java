package com.demo.integrationmap.server.collect;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;
import com.demo.integrationmap.server.GraphService;
import com.demo.integrationmap.server.config.MapProperties;
import com.demo.integrationmap.server.graph.DataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Gets every service's descriptor.
 * <p>
 * Live mode: polls the services at startup, every poll-interval, more often while a service isn't UP, and on
 * demand. Keeps the last good descriptor on disk so a restart doesn't lose the map. A service never silently
 * drops off: it goes STALE (last data kept) or NO_DATA (placeholder).
 * <p>
 * Offline mode ({@code integration-map.snapshot-dir}): reads the descriptors from a folder instead, at startup
 * and on refresh, and never touches the network.
 */
@Component
public class DescriptorCollector {

    private static final Logger log = LoggerFactory.getLogger(DescriptorCollector.class);

    private final MapProperties properties;
    private final GraphService graphs;
    private final Map<String, ServiceState> states = new ConcurrentHashMap<>();
    /** The configured services, plus (offline) the ones found only in the snapshot folder. */
    private volatile List<MapProperties.Service> services;
    private volatile Instant snapshotTakenAt;
    private final ExecutorService pollers = Executors.newVirtualThreadPerTaskExecutor();
    private final DescriptorFetcher fetcher;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "descriptor-poller");
        t.setDaemon(true);
        return t;
    });
    private final Object pollLock = new Object();

    public DescriptorCollector(MapProperties properties, GraphService graphs) {
        this.properties = properties;
        this.graphs = graphs;
        this.services = List.copyOf(properties.getServices());
        this.fetcher = new DescriptorFetcher(properties.getConnectTimeout(), properties.getReadTimeout(), pollers);
    }

    @PostConstruct
    void start() {
        if (properties.snapshotMode()) {
            loadSnapshot();
            return;
        }
        for (MapProperties.Service service : properties.getServices()) {
            ServiceState state = ServiceState.initial(service);
            Optional<String> saved = readSaved(service.getName());
            if (saved.isPresent()) {
                try {
                    Descriptor descriptor = DescriptorJson.read(saved.get());
                    Instant savedAt = Files.getLastModifiedTime(savedPath(service.getName())).toInstant();
                    state = new ServiceState(service, ServiceStatus.STALE, descriptor, saved.get(), savedAt,
                            Instant.now(), "ещё не опрошен после запуска сервера");
                } catch (Exception e) {
                    log.warn("Сохранённый дескриптор {} не читается, пропускаю: {}", service.getName(), e.getMessage());
                }
            }
            states.put(service.getName(), state);
        }
        rebuild();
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

    /** Services in configured order (offline: then the ones found only in the folder). */
    public List<ServiceState> states() {
        List<ServiceState> result = new ArrayList<>();
        for (MapProperties.Service service : services) {
            ServiceState state = states.get(service.getName());
            result.add(state == null ? ServiceState.initial(service) : state);
        }
        return result;
    }

    public Optional<ServiceState> state(String name) {
        return Optional.ofNullable(states.get(name));
    }

    /** Live: polls every service now. Offline: reads the snapshot folder again. Then rebuilds the graph. */
    public void pollAll() {
        if (properties.snapshotMode()) {
            loadSnapshot();
        } else {
            poll(services);
        }
    }

    private void rebuild() {
        graphs.rebuild(states(), properties.snapshotMode() ? DataSource.snapshot(snapshotTakenAt) : DataSource.LIVE);
    }

    // ------------------------------------------------------------------------------------------ offline

    private void loadSnapshot() {
        synchronized (pollLock) {
            Path dir = Path.of(properties.getSnapshotDir()).toAbsolutePath().normalize();
            SnapshotFolder.Contents contents;
            try {
                contents = SnapshotFolder.read(dir);
            } catch (IOException e) {
                throw new IllegalStateException("Не удалось прочитать папку снимка " + dir + ": " + e, e);
            }
            contents.skipped().forEach(s -> log.warn("Пропускаю {}: {}", s.file().getFileName(), s.reason()));
            List<SnapshotFolder.Entry> unused = new ArrayList<>(contents.entries());
            List<MapProperties.Service> all = new ArrayList<>();
            Map<String, ServiceState> next = new HashMap<>();
            Instant newest = null;
            for (MapProperties.Service service : properties.getServices()) {
                String file = SnapshotFolder.fileName(service.getName());
                SnapshotFolder.Entry entry = take(unused, e -> e.file().getFileName().toString().equals(file));
                if (entry == null) {
                    entry = take(unused, e -> e.reportedName().equals(service.getName()));
                }
                all.add(service);
                if (entry == null) {
                    next.put(service.getName(), new ServiceState(service, ServiceStatus.NO_DATA, null, null, null, null,
                            "в папке снимка нет файла " + file));
                } else {
                    next.put(service.getName(), ServiceState.initial(service).up(entry.descriptor(), entry.json(), entry.modified()));
                    newest = newest == null || entry.modified().isAfter(newest) ? entry.modified() : newest;
                }
            }
            for (SnapshotFolder.Entry entry : unused) {
                String name = entry.reportedName();
                if (next.containsKey(name)) {
                    log.warn("Пропускаю {}: сервис {} уже загружен из другого файла", entry.file().getFileName(), name);
                    continue;
                }
                MapProperties.Service service = new MapProperties.Service();
                service.setName(name);
                all.add(service);
                next.put(name, ServiceState.initial(service).up(entry.descriptor(), entry.json(), entry.modified()));
                newest = newest == null || entry.modified().isAfter(newest) ? entry.modified() : newest;
            }
            states.keySet().retainAll(next.keySet());
            states.putAll(next);
            services = List.copyOf(all);
            snapshotTakenAt = newest;
            long withData = next.values().stream().filter(s -> s.descriptor() != null).count();
            log.info("Офлайн-режим, папка {}: сервисов с данными — {}, без данных — {}", dir, withData, next.size() - withData);
            rebuild();
        }
    }

    private static SnapshotFolder.Entry take(List<SnapshotFolder.Entry> entries, Predicate<SnapshotFolder.Entry> match) {
        for (Iterator<SnapshotFolder.Entry> it = entries.iterator(); it.hasNext(); ) {
            SnapshotFolder.Entry entry = it.next();
            if (match.test(entry)) {
                it.remove();
                return entry;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------ live

    private void pollAllQuietly() {
        try {
            pollAll();
        } catch (Throwable e) {
            log.warn("Опрос не удался: {}", e.toString());
        }
    }

    private void retryNotUp() {
        try {
            List<MapProperties.Service> notUp = services.stream()
                    .filter(s -> states.get(s.getName()) == null || states.get(s.getName()).status() != ServiceStatus.UP)
                    .toList();
            if (!notUp.isEmpty()) {
                poll(notUp);
            }
        } catch (Throwable e) {
            log.warn("Повторный опрос не удался: {}", e.toString());
        }
    }

    private void poll(Collection<MapProperties.Service> toPoll) {
        synchronized (pollLock) {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (MapProperties.Service service : toPoll) {
                futures.add(CompletableFuture.runAsync(() -> pollOne(service), pollers));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            rebuild();
        }
    }

    private void pollOne(MapProperties.Service service) {
        Instant now = Instant.now();
        ServiceState current = states.getOrDefault(service.getName(), ServiceState.initial(service));
        DescriptorFetcher.Result result = fetcher.fetch(service.effectiveDescriptorUrl(), service.getHeaders());
        ServiceState next;
        if (result.ok()) {
            next = current.up(result.descriptor(), result.json(), now);
            save(service.getName(), result.json());
        } else {
            next = current.failed(result.error(), now);
        }
        if (current.status() != next.status()) {
            log.info("{}: теперь {}{}", service.getName(), next.status(),
                    next.lastError() == null ? "" : " (" + next.lastError() + ")");
        }
        states.put(service.getName(), next);
    }

    private Path savedPath(String name) {
        return Path.of(properties.getDataDir(), "descriptors", SnapshotFolder.fileName(name));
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
            log.warn("Не удалось сохранить дескриптор {} в {}: {}", name, path, e.getMessage());
        }
    }
}
