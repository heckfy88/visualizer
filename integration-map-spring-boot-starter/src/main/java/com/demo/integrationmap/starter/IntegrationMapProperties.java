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
     * Turns the library on everywhere. Off by default: the descriptor shows internal topology, so keep it
     * out of production (see enabled-profiles). false turns it off even where enabled-profiles match.
     */
    private boolean enabled = false;

    /**
     * Turns the library on only where the active Spring profiles match, e.g. "!prod" for everywhere
     * except prod (quote it in YAML). Takes profile expressions with !, & and |; several values match
     * if any one does, so exclude two profiles with "!prod & !preprod".
     */
    private List<String> enabledProfiles = new ArrayList<>();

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

    public List<String> getEnabledProfiles() {
        return enabledProfiles;
    }

    public void setEnabledProfiles(List<String> enabledProfiles) {
        this.enabledProfiles = enabledProfiles;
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
