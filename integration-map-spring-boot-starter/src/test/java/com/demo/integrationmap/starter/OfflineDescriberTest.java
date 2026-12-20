package com.demo.integrationmap.starter;

import com.acme.fixture.FixtureApplication;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The {@code describe} command's descriptor: built from the fixture's bean definitions without starting it, with
 * the same configuration, it is the descriptor the running fixture serves.
 */
@FixtureTest
class OfflineDescriberTest {

    @Autowired
    DescriptorHolder holder;

    @Test
    void sameDescriptorAsTheRunningService() throws Exception {
        JsonNode live = holder.await(Duration.ofSeconds(30));
        String[] args = Arrays.stream(FixtureTest.class.getAnnotation(SpringBootTest.class).properties())
                .map(property -> "--" + property)
                .toArray(String[]::new);

        OfflineDescriber.Result result = OfflineDescriber.describe(FixtureApplication.class, args);
        JsonNode offline = DescriptorScanner.toJson(result.descriptor());

        assertThat(offline.get("operations")).isNotEmpty();
        assertThat(differences(withoutTime(live), withoutTime(offline))).isEmpty();
        assertThat(result.summary()).startsWith(live.get("operations").size() + " operations");
    }

    @Test
    void failureReasonIsOneLine() {
        RuntimeException e = new RuntimeException(new java.lang.reflect.InvocationTargetException(
                new IllegalStateException("Failed to load\nconfig", new java.net.ConnectException("refused"))));
        assertThat(OfflineDescriber.reason(e))
                .isEqualTo("IllegalStateException: Failed to load config ← ConnectException: refused");
    }

    private static JsonNode withoutTime(JsonNode descriptor) {
        ObjectNode copy = descriptor.deepCopy();
        copy.remove("generatedAt");
        return copy;
    }

    /** Readable differences: one line per path where the two trees disagree. */
    static List<String> differences(JsonNode live, JsonNode offline) {
        List<String> result = new ArrayList<>();
        diff("$", live, offline, result);
        return result;
    }

    private static void diff(String path, JsonNode live, JsonNode offline, List<String> result) {
        if (live == null || offline == null || live.getNodeType() != offline.getNodeType()) {
            result.add(path + ": live=" + live + " offline=" + offline);
            return;
        }
        if (live.isObject()) {
            TreeSet<String> names = new TreeSet<>();
            live.fieldNames().forEachRemaining(names::add);
            offline.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                diff(path + "." + name, live.get(name), offline.get(name), result);
            }
        } else if (live.isArray()) {
            if (live.size() != offline.size()) {
                result.add(path + ": live has " + live.size() + " items, offline " + offline.size()
                        + "\n  live=" + live + "\n  offline=" + offline);
                return;
            }
            Iterator<JsonNode> a = live.elements();
            Iterator<JsonNode> b = offline.elements();
            for (int i = 0; a.hasNext(); i++) {
                diff(path + "[" + i + "]", a.next(), b.next(), result);
            }
        } else if (!live.equals(offline)) {
            result.add(path + ": live=" + live + " offline=" + offline);
        }
    }
}
