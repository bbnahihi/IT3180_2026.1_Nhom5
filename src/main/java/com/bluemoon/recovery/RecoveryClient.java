package com.bluemoon.recovery;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public final class RecoveryClient {
    private final URI endpoint;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public RecoveryClient(URI endpoint) {
        boolean secure = "https".equalsIgnoreCase(endpoint.getScheme());
        boolean loopback = "http".equalsIgnoreCase(endpoint.getScheme()) && "127.0.0.1".equals(endpoint.getHost());
        if ((!secure && !loopback) || endpoint.getHost() == null || endpoint.getRawUserInfo() != null
                || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null) {
            throw new IllegalArgumentException("Recovery URL requires HTTPS or an IPv4 loopback address.");
        }
        String url = endpoint.toASCIIString();
        this.endpoint = URI.create(url.endsWith("/") ? url : url + "/");
    }

    public static RecoveryClient configured() {
        String value = System.getenv("BLUEMOON_RECOVERY_URL");
        if (value == null || value.isBlank()) return null;
        try {
            return new RecoveryClient(URI.create(value.strip()));
        } catch (IllegalArgumentException exception) {
            System.getLogger(RecoveryClient.class.getName()).log(System.Logger.Level.WARNING, "Invalid recovery service URL.");
            return null;
        }
    }

    public CompletableFuture<UUID> request(String nationalId, String phone) {
        return post("request", Map.of("nationalId", nationalId, "phone", phone)).thenApply(response -> {
            if (response.statusCode() != 202) throw responseError(response.statusCode());
            return UUID.fromString(response.body().strip());
        });
    }

    public CompletableFuture<Boolean> complete(UUID id, String otp, String password, String confirmation) {
        return post("complete", Map.of("challengeId", id.toString(), "otp", otp, "password", password,
                "confirmation", confirmation)).thenApply(response -> switch (response.statusCode()) {
                    case 204 -> true;
                    case 422 -> false;
                    default -> throw responseError(response.statusCode());
                });
    }

    private CompletableFuture<HttpResponse<String>> post(String operation, Map<String, String> fields) {
        String form = fields.entrySet().stream().map(entry -> entry.getKey() + "="
                + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        var request = HttpRequest.newBuilder(endpoint.resolve(operation)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8)).build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static IllegalStateException responseError(int status) {
        return new IllegalStateException(status == 429 ? "Dịch vụ đang nhận nhiều yêu cầu. Vui lòng thử lại sau một phút."
                : "Dịch vụ khôi phục chưa xử lý được yêu cầu. Vui lòng thử lại hoặc liên hệ Ban quản trị.");
    }
}
