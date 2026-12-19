package com.demo.integrationmap.server.graph;

import java.util.Locale;

/** Host and path parts of urls, parsed leniently (underscores and unusual hosts included). */
public final class Hosts {

    private Hosts() {
    }

    /** Host of a url, lower case, without port or user info; null when there is none. */
    public static String host(String url) {
        String authority = authority(url);
        if (authority == null) {
            return null;
        }
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        if (authority.startsWith("[")) {
            int end = authority.indexOf(']');
            return end > 0 ? authority.substring(0, end + 1).toLowerCase(Locale.ROOT) : null;
        }
        int colon = authority.indexOf(':');
        String host = colon >= 0 ? authority.substring(0, colon) : authority;
        return host.isBlank() ? null : host.toLowerCase(Locale.ROOT);
    }

    /** Path of a url ("" when none). */
    public static String path(String url) {
        if (url == null) {
            return "";
        }
        int scheme = url.indexOf("://");
        String rest = scheme >= 0 ? url.substring(scheme + 3) : url;
        int slash = rest.indexOf('/');
        if (slash < 0) {
            return "";
        }
        String path = rest.substring(slash);
        int query = path.indexOf('?');
        return query >= 0 ? path.substring(0, query) : path;
    }

    /** {@code scheme://authority} of a url. */
    public static String origin(String url) {
        if (url == null) {
            return null;
        }
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return null;
        }
        String rest = url.substring(scheme + 3);
        int slash = rest.indexOf('/');
        return url.substring(0, scheme + 3) + (slash < 0 ? rest : rest.substring(0, slash));
    }

    /** First DNS label: {@code product-catalog-service.cards.svc.cluster.local} → {@code product-catalog-service}. */
    public static String firstLabel(String host) {
        if (host == null) {
            return null;
        }
        if (host.startsWith("[") || host.matches("\\d+(\\.\\d+){3}")) {
            return host;
        }
        int dot = host.indexOf('.');
        return dot < 0 ? host : host.substring(0, dot);
    }

    private static String authority(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        int scheme = url.indexOf("://");
        String rest = scheme >= 0 ? url.substring(scheme + 3) : url;
        int end = rest.length();
        for (char c : new char[]{'/', '?', '#'}) {
            int i = rest.indexOf(c);
            if (i >= 0 && i < end) {
                end = i;
            }
        }
        return rest.substring(0, end);
    }
}
