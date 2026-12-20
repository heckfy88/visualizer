package com.demo.integrationmap.starter;

import org.springframework.boot.autoconfigure.condition.ConditionMessage;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.Arrays;
import java.util.List;

/**
 * Decides whether the starter runs:
 * <ul>
 *   <li>{@code integration-map.enabled=false} turns it off, whatever else is set;</li>
 *   <li>{@code integration-map.enabled-profiles} (Spring profile expressions, e.g. {@code "!prod"}) turns it on
 *       only where the active profiles match, with or without {@code enabled=true};</li>
 *   <li>otherwise it runs only with {@code integration-map.enabled=true}, everywhere.</li>
 * </ul>
 * Any value of {@code enabled} other than {@code true} counts as off, as with {@code @ConditionalOnProperty}.
 */
class OnIntegrationMapEnabledCondition extends SpringBootCondition {

    static final String ENABLED = "integration-map.enabled";
    static final String ENABLED_PROFILES = "integration-map.enabled-profiles";

    @Override
    public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Environment environment = context.getEnvironment();
        Binder binder = Binder.get(environment);
        String enabled = binder.bind(ENABLED, String.class).map(String::trim).orElse(null);
        List<String> profiles = binder.bind(ENABLED_PROFILES, Bindable.listOf(String.class)).orElse(List.of())
                .stream().map(String::trim).filter(p -> !p.isEmpty()).toList();
        ConditionMessage.Builder message = ConditionMessage.forCondition("Integration map");

        if (enabled != null && !enabled.equalsIgnoreCase("true")) {
            return ConditionOutcome.noMatch(message.because(ENABLED + " is " + enabled));
        }
        if (profiles.isEmpty()) {
            return enabled != null
                    ? ConditionOutcome.match(message.because(ENABLED + " is true"))
                    : ConditionOutcome.noMatch(message.because("neither " + ENABLED + " nor " + ENABLED_PROFILES + " is set"));
        }
        String active = Arrays.toString(environment.getActiveProfiles());
        return environment.acceptsProfiles(Profiles.of(profiles.toArray(String[]::new)))
                ? ConditionOutcome.match(message.because("active profiles " + active + " match " + profiles))
                : ConditionOutcome.noMatch(message.because("active profiles " + active + " do not match " + profiles));
    }
}
