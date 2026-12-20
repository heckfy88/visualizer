package com.demo.integrationmap.server.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code integration-map.*}: which services to poll, how to classify endpoints, what counts as sensitive,
 * and the process presets. Lives in map-config/application.yml, mounted into the container.
 */
@ConfigurationProperties("integration-map")
public class MapProperties {

    /** Shown under the app name in the UI header, e.g. the business domain; optional. */
    private String title;
    /** How often every service is polled. */
    private Duration pollInterval = Duration.ofSeconds(30);
    /** How often services that are not UP are tried again in between. */
    private Duration retryInterval = Duration.ofSeconds(5);
    private Duration connectTimeout = Duration.ofSeconds(2);
    private Duration readTimeout = Duration.ofSeconds(5);
    /** Where the last good descriptor of every service is kept. */
    private String dataDir = "./data";
    /**
     * Offline mode: read the descriptors from this folder ({@code <service>.json}, as written by the
     * {@code export} command) instead of polling the services. Services found there but not listed under
     * {@code services} are added by the name they report.
     */
    private String snapshotDir;
    private List<Service> services = new ArrayList<>();
    /** REST_IN paths matching these are UI-facing; the rest are internal. */
    private List<String> uiPathPatterns = new ArrayList<>(List.of("/ui/**"));
    /** REST_IN paths matching these are technical (hidden by default). */
    private List<String> technicalPathPatterns = new ArrayList<>(List.of("/internal/admin/**"));
    /** A service called by at least this many others, and calling nothing, is a hub. */
    private int hubMinCallers = 3;
    /** Field and parameter names matching any of these regexes are sensitive. */
    private List<String> sensitiveFieldPatterns = new ArrayList<>();
    private List<Preset> presets = new ArrayList<>();

    public static class Service {
        /** Id of the service on the map. */
        private String name;
        /** How the server reaches the service, context path included. */
        private String url;
        /** Where people reach it, for "Open Swagger UI". */
        private String publicUrl;
        /** Defaults to {@code <url>/actuator/integrations}. */
        private String descriptorUrl;
        /** Extra request headers for the descriptor, e.g. {@code Authorization: Bearer ${ACTUATOR_TOKEN}}. */
        private Map<String, String> headers = new LinkedHashMap<>();

        public String effectiveDescriptorUrl() {
            if (descriptorUrl != null && !descriptorUrl.isBlank()) {
                return descriptorUrl;
            }
            String base = url == null ? "" : url.replaceAll("/+$", "");
            return base + "/actuator/integrations";
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getPublicUrl() { return publicUrl; }
        public void setPublicUrl(String publicUrl) { this.publicUrl = publicUrl; }
        public String getDescriptorUrl() { return descriptorUrl; }
        public void setDescriptorUrl(String descriptorUrl) { this.descriptorUrl = descriptorUrl; }
        public Map<String, String> getHeaders() { return headers; }
        public void setHeaders(Map<String, String> headers) { this.headers = headers; }
    }

    public static class Preset {
        private String id;
        private String name;
        private String description;
        private Entry entry = new Entry();

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public Entry getEntry() { return entry; }
        public void setEntry(Entry entry) { this.entry = entry; }
    }

    /** A REST endpoint (service, method, path), an operation id (service, operation) or a topic. */
    public static class Entry {
        private String service;
        private String method;
        private String path;
        private String topic;
        private String operation;

        public String getService() { return service; }
        public void setService(String service) { this.service = service; }
        public String getMethod() { return method; }
        public void setMethod(String method) { this.method = method; }
        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }
        public String getTopic() { return topic; }
        public void setTopic(String topic) { this.topic = topic; }
        public String getOperation() { return operation; }
        public void setOperation(String operation) { this.operation = operation; }
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Duration getPollInterval() { return pollInterval; }
    public void setPollInterval(Duration pollInterval) { this.pollInterval = pollInterval; }
    public Duration getRetryInterval() { return retryInterval; }
    public void setRetryInterval(Duration retryInterval) { this.retryInterval = retryInterval; }
    public Duration getConnectTimeout() { return connectTimeout; }
    public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
    public Duration getReadTimeout() { return readTimeout; }
    public void setReadTimeout(Duration readTimeout) { this.readTimeout = readTimeout; }
    public String getDataDir() { return dataDir; }
    public void setDataDir(String dataDir) { this.dataDir = dataDir; }
    public String getSnapshotDir() { return snapshotDir; }
    public void setSnapshotDir(String snapshotDir) { this.snapshotDir = snapshotDir; }
    public boolean snapshotMode() { return snapshotDir != null && !snapshotDir.isBlank(); }
    public List<Service> getServices() { return services; }
    public void setServices(List<Service> services) { this.services = services; }
    public List<String> getUiPathPatterns() { return uiPathPatterns; }
    public void setUiPathPatterns(List<String> uiPathPatterns) { this.uiPathPatterns = uiPathPatterns; }
    public List<String> getTechnicalPathPatterns() { return technicalPathPatterns; }
    public void setTechnicalPathPatterns(List<String> technicalPathPatterns) { this.technicalPathPatterns = technicalPathPatterns; }
    public int getHubMinCallers() { return hubMinCallers; }
    public void setHubMinCallers(int hubMinCallers) { this.hubMinCallers = hubMinCallers; }
    public List<String> getSensitiveFieldPatterns() { return sensitiveFieldPatterns; }
    public void setSensitiveFieldPatterns(List<String> sensitiveFieldPatterns) { this.sensitiveFieldPatterns = sensitiveFieldPatterns; }
    public List<Preset> getPresets() { return presets; }
    public void setPresets(List<Preset> presets) { this.presets = presets; }
}
