package com.demo.integrationmap.starter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code integration-map.*} settings of a service.
 */
@ConfigurationProperties("integration-map")
public class IntegrationMapProperties {

    /**
     * Turns the library on. Off by default: the descriptor shows internal topology, so enable it in
     * sandbox profiles only.
     */
    private boolean enabled = false;

    /** Team that owns the service. */
    private String team;

    /** One line about what the service does. */
    private String description;

    /** Extra packages to treat as app code, e.g. shared Feign client libraries. */
    private List<String> scanPackages = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTeam() {
        return team;
    }

    public void setTeam(String team) {
        this.team = team;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> getScanPackages() {
        return scanPackages;
    }

    public void setScanPackages(List<String> scanPackages) {
        this.scanPackages = scanPackages;
    }
}
