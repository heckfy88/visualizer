package com.demo.integrationmap.server.collect;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Fetches one service's descriptor ({@code GET <url>/actuator/integrations}). Used by the live collector
 * and by the {@code export} command. Errors are short Russian sentences: they end up in the UI.
 */
public final class DescriptorFetcher {

    /** Either {@code json} + {@code descriptor}, or {@code error}. */
    public record Result(String json, Descriptor descriptor, String error) {
        public boolean ok() {
            return descriptor != null;
        }
    }

    private final HttpClient http;
    private final Duration readTimeout;

    public DescriptorFetcher(Duration connectTimeout, Duration readTimeout, Executor executor) {
        this.readTimeout = readTimeout;
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NORMAL);
        if (executor != null) {
            builder.executor(executor);
        }
        this.http = builder.build();
    }

    public Result fetch(String url, Map<String, String> headers) {
        HttpRequest.Builder request;
        try {
            request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(readTimeout)
                    .header("Accept", "application/json")
                    .GET();
        } catch (IllegalArgumentException e) {
            return new Result(null, null, "неверный адрес " + url + ": " + e.getMessage());
        }
        if (headers != null) {
            for (Map.Entry<String, String> header : headers.entrySet()) {
                try {
                    request.header(header.getKey(), header.getValue());
                } catch (IllegalArgumentException e) {
                    return new Result(null, null, "неверный заголовок " + header.getKey() + ": " + e.getMessage());
                }
            }
        }
        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(null, null, "прервано");
        } catch (Exception e) {
            return new Result(null, null, describe(e));
        }
        int status = response.statusCode();
        if (status == 200) {
            try {
                Descriptor descriptor = DescriptorJson.read(response.body());
                if (!isDescriptor(descriptor)) {
                    return new Result(null, null, "ответ " + url + " не похож на дескриптор (нет formatVersion и service)");
                }
                return new Result(response.body(), descriptor, null);
            } catch (Exception e) {
                return new Result(null, null, "ответ " + url + " не похож на дескриптор (" + e.getClass().getSimpleName() + ")");
            }
        }
        return new Result(null, null, switch (status) {
            case 503 -> "сервис ещё сканирует себя (HTTP 503)";
            case 401, 403 -> "HTTP " + status + " от " + url + ": нужна авторизация — задайте headers для этого сервиса";
            case 404 -> "HTTP 404 от " + url + ": эндпоинта нет — подключён ли стартер, включён ли он"
                    + " (integration-map.enabled=true или профиль сервиса подходит под integration-map.enabled-profiles)"
                    + " и открыт ли integrations в management.endpoints.web.exposure.include?";
            default -> "HTTP " + status + " от " + url;
        });
    }

    /** Any JSON object parses into a Descriptor; a real one has a format version or a service block. */
    public static boolean isDescriptor(Descriptor descriptor) {
        return descriptor != null && (descriptor.formatVersion() > 0 || descriptor.service() != null);
    }

    private static String describe(Exception e) {
        if (e instanceof java.net.http.HttpTimeoutException) {
            return "превышено время ожидания";
        }
        if (e instanceof java.net.ConnectException) {
            return "соединение отклонено или хост недоступен";
        }
        if (e instanceof java.nio.channels.UnresolvedAddressException || e.getCause() instanceof java.nio.channels.UnresolvedAddressException
                || e instanceof java.net.UnknownHostException) {
            return "неизвестный хост";
        }
        if (e instanceof javax.net.ssl.SSLException) {
            return "ошибка TLS: " + e.getMessage();
        }
        String message = e.getMessage();
        return e.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
