package com.demo.integrationmap.starter;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.ServiceInfo;
import com.demo.integrationmap.model.Warning;
import com.demo.integrationmap.model.WarningCode;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.core.util.Json;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Builds the descriptor once, on a background daemon thread, right after the application is ready.
 * Never throws into the host: a failure becomes a SCAN_FAILED warning in the descriptor.
 */
public class DescriptorScanner implements ApplicationListener<ApplicationReadyEvent> {

    private static final Log log = LogFactory.getLog(DescriptorScanner.class);

    private final ApplicationContext applicationContext;
    private final DescriptorBuilder builder;
    private final DescriptorHolder holder;
    private final AtomicBoolean started = new AtomicBoolean();

    public DescriptorScanner(ApplicationContext applicationContext, DescriptorBuilder builder, DescriptorHolder holder) {
        this.applicationContext = applicationContext;
        this.builder = builder;
        this.holder = holder;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (event.getApplicationContext() != applicationContext || !started.compareAndSet(false, true)) {
            return;
        }
        Thread thread = new Thread(this::scan, "integration-map-scan");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    void scan() {
        long start = System.nanoTime();
        try {
            Descriptor descriptor = builder.build();
            holder.set(toJson(descriptor));
            log.info("Integration map ready in " + (System.nanoTime() - start) / 1_000_000 + " ms: " + builder.summary());
        } catch (Throwable e) {
            log.warn("Integration map scan failed: " + e);
            try {
                String name = applicationContext.getEnvironment().getProperty("spring.application.name", "application");
                Descriptor failed = new Descriptor(Descriptor.FORMAT_VERSION,
                        Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                        new ServiceInfo(name, null, null, null, null), List.of(), Map.of(),
                        List.of(Warning.of(WarningCode.SCAN_FAILED, null, null, "Сканирование интеграций не удалось: " + e)));
                holder.set(toJson(failed));
            } catch (Throwable ignored) {
                // nothing more we can do; the endpoint keeps answering 503
            }
        }
    }

    /**
     * A plain JSON tree, written with swagger-core's own mapper (a plain mapper would leak internal
     * fields of swagger's Schema objects), so the actuator's mapper has nothing left to get wrong.
     */
    static JsonNode toJson(Descriptor descriptor) {
        return Json.mapper().valueToTree(descriptor);
    }
}
