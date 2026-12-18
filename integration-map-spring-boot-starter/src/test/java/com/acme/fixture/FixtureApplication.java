package com.acme.fixture;

import com.acme.fixture.kafka.FixtureTopicsProperties;
import com.acme.fixture.kafka.RecordTopicsProperties;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.acme.ghost.GhostClient;

import java.lang.reflect.Proxy;
import java.util.concurrent.Executor;

@SpringBootApplication
@EnableScheduling
@EnableFeignClients(basePackages = {"com.acme.fixture", "com.acme.shared"})
@EnableConfigurationProperties({FixtureTopicsProperties.class, RecordTopicsProperties.class})
public class FixtureApplication {

    @Bean
    @Primary
    Executor fixtureExecutor() {
        return Runnable::run;
    }

    /** A client bean OpenFeign never sees: its url has an unresolvable placeholder. */
    @Bean
    GhostClient ghostClient() {
        return (GhostClient) Proxy.newProxyInstance(GhostClient.class.getClassLoader(),
                new Class<?>[]{GhostClient.class}, (proxy, method, args) -> null);
    }
}
