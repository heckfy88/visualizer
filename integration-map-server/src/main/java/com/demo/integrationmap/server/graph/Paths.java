package com.demo.integrationmap.server.graph;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Path normalization and matching. Templates ({@code {id}}, {@code {id:\d+}}) become {@code {}};
 * doubled and trailing slashes go away.
 */
public final class Paths {

    private Paths() {
    }

    /** Joins path parts with single slashes; "" parts are skipped; the result starts with "/". */
    public static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            String p = part.trim();
            if (!p.startsWith("/")) {
                sb.append('/');
            }
            sb.append(p);
        }
        String joined = sb.toString().replaceAll("/{2,}", "/");
        while (joined.length() > 1 && joined.endsWith("/")) {
            joined = joined.substring(0, joined.length() - 1);
        }
        return joined.isEmpty() ? "/" : joined;
    }

    /** {@code /a//b/{id:\d{3}}/} → {@code /a/b/{}}. */
    public static String normalize(String path) {
        if (path == null) {
            return "/";
        }
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '{') {
                if (depth == 0) {
                    sb.append("{}");
                }
                depth++;
            } else if (c == '}') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0) {
                sb.append(c);
            }
        }
        return join(sb.toString());
    }

    public static List<String> segments(String normalized) {
        if (normalized == null || normalized.equals("/")) {
            return List.of();
        }
        return new ArrayList<>(Arrays.asList(normalized.substring(1).split("/")));
    }

    /**
     * How well a called path matches an endpoint path (both normalized): -1 when it doesn't, higher is more
     * specific. Every segment must be equal or a template on either side.
     */
    public static int score(String called, String endpoint) {
        List<String> a = segments(called);
        List<String> b = segments(endpoint);
        if (a.size() != b.size()) {
            return -1;
        }
        int score = 0;
        for (int i = 0; i < a.size(); i++) {
            String x = a.get(i);
            String y = b.get(i);
            boolean xt = x.equals("{}");
            boolean yt = y.equals("{}");
            if (!xt && !yt) {
                if (!x.equals(y)) {
                    return -1;
                }
                score += 3; // literal on both sides: most specific
            } else if (xt && yt) {
                score += 2;
            } else if (yt) {
                score += 1; // endpoint template accepts the literal
            }
            // a caller template against an endpoint literal is allowed but adds nothing
        }
        return score;
    }

    public static boolean methodsMatch(String called, String endpoint) {
        if (called == null || endpoint == null) {
            return false;
        }
        return called.equalsIgnoreCase(endpoint) || "ANY".equalsIgnoreCase(endpoint) || "ANY".equalsIgnoreCase(called);
    }
}
