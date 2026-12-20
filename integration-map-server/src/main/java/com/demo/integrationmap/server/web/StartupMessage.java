package com.demo.integrationmap.server.web;

import com.demo.integrationmap.server.config.MapProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/** One line with the UI address, so a local run doesn't have to dig through the startup log. */
@Component
class StartupMessage implements ApplicationListener<WebServerInitializedEvent> {

    private static final Logger log = LoggerFactory.getLogger(StartupMessage.class);

    private final MapProperties properties;

    StartupMessage(MapProperties properties) {
        this.properties = properties;
    }

    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        String mode = properties.snapshotMode()
                ? "офлайн-режим, снимок из " + Path.of(properties.getSnapshotDir()).toAbsolutePath().normalize()
                : "опрос сервисов: " + properties.getServices().size();
        log.info("Карта интеграций: http://localhost:{}  ({})", event.getWebServer().getPort(), mode);
    }
}
