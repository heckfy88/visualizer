package com.acme.fixture.kafka;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fixture.props")
public class FixtureTopicsProperties {

    private final Topics topics = new Topics();

    public Topics getTopics() {
        return topics;
    }

    public static class Topics {
        private String shipped;

        public String getShipped() {
            return shipped;
        }

        public void setShipped(String shipped) {
            this.shipped = shipped;
        }
    }
}
