package com.demo.integrationmap.starter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** When the starter runs: integration-map.enabled, integration-map.enabled-profiles and the active profiles. */
class EnablementTest {

    private static final String NOT_PROD = "integration-map.enabled-profiles=!prod";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(IntegrationMapAutoConfiguration.class));

    @Test
    void offUntilSwitchedOn() {
        assertRuns(false);
        assertRuns(false, "spring.profiles.active=stage");
    }

    @Test
    void enabledTrueRunsEverywhere() {
        assertRuns(true, "integration-map.enabled=true");
        assertRuns(true, "integration-map.enabled=true", "spring.profiles.active=prod");
    }

    @Test
    void notProdRunsEverywhereButProd() {
        assertRuns(true, NOT_PROD);                                   // no profile at all, e.g. a local run
        assertRuns(true, NOT_PROD, "spring.profiles.active=stage");
        assertRuns(false, NOT_PROD, "spring.profiles.active=prod");
        assertRuns(false, NOT_PROD, "spring.profiles.active=prod,eu");
    }

    @Test
    void profilesStillApplyWithEnabledTrue() {
        assertRuns(true, "integration-map.enabled=true", NOT_PROD, "spring.profiles.active=stage");
        assertRuns(false, "integration-map.enabled=true", NOT_PROD, "spring.profiles.active=prod");
    }

    @Test
    void enabledFalseWins() {
        assertRuns(false, "integration-map.enabled=false", NOT_PROD, "spring.profiles.active=stage");
        assertRuns(false, "integration-map.enabled=false", NOT_PROD);
    }

    @Test
    void severalValuesMatchIfAnyDoes() {
        assertRuns(true, "integration-map.enabled-profiles=dev,stage", "spring.profiles.active=stage");
        assertRuns(false, "integration-map.enabled-profiles=dev,stage", "spring.profiles.active=prod");
        assertRuns(false, "integration-map.enabled-profiles=dev,stage");
        // the YAML list form binds the same way
        assertRuns(true, "integration-map.enabled-profiles[0]=dev", "integration-map.enabled-profiles[1]=stage",
                "spring.profiles.active=dev");
    }

    @Test
    void expressionExcludesSeveralProfiles() {
        String neither = "integration-map.enabled-profiles=!prod & !preprod";
        assertRuns(false, neither, "spring.profiles.active=preprod");
        assertRuns(false, neither, "spring.profiles.active=prod");
        assertRuns(true, neither, "spring.profiles.active=stage");
    }

    @Test
    void environmentVariablesWork() {
        // as set in a deployment: INTEGRATIONMAP_ENABLEDPROFILES=!prod or INTEGRATIONMAP_ENABLED=true
        assertRuns(true, Map.of("INTEGRATIONMAP_ENABLEDPROFILES", "!prod"), "spring.profiles.active=stage");
        assertRuns(false, Map.of("INTEGRATIONMAP_ENABLEDPROFILES", "!prod"), "spring.profiles.active=prod");
        assertRuns(true, Map.of("INTEGRATIONMAP_ENABLED", "true"));
    }

    private void assertRuns(boolean expected, String... properties) {
        assertRuns(expected, Map.of(), properties);
    }

    private void assertRuns(boolean expected, Map<String, Object> environmentVariables, String... properties) {
        String setup = environmentVariables + " " + String.join(" ", properties);
        runner.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource(
                                "test-" + StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, environmentVariables)))
                .withPropertyValues(properties)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    if (expected) {
                        assertThat(context).as("starter should run with %s", setup)
                                .hasSingleBean(IntegrationsEndpoint.class).hasSingleBean(DescriptorScanner.class);
                    } else {
                        assertThat(context).as("starter should stay off with %s", setup)
                                .doesNotHaveBean(IntegrationsEndpoint.class).doesNotHaveBean(DescriptorScanner.class);
                    }
                });
    }
}
