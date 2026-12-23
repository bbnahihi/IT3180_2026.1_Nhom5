package com.bluemoon.recovery;

import com.bluemoon.config.DatabaseProvider;
import com.bluemoon.config.DatabaseBootstrap;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class RecoveryServer implements AutoCloseable {
    private static final int MAX_BODY = 4096;
    private static final System.Logger LOG = System.getLogger(RecoveryServer.class.getName());
    private final HttpServer server;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().daemon().name("recovery-http-", 0).factory());
    private final RateLimit requests = new RateLimit(30);
    private final RateLimit completions = new RateLimit(120);

    public RecoveryServer(int port, RecoveryService recovery) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 16);
        server.setExecutor(workers);
        server.createContext("/request", exchange -> handle(exchange, "/request", requests,
                Set.of("nationalId", "phone"), fields -> new Reply(202,
                        recovery.request(fields.get("nationalId"), fields.get("phone")).toString())));
        server.createContext("/complete", exchange -> handle(exchange, "/complete", completions,
                Set.of("challengeId", "otp", "password", "confirmation"), fields -> new Reply(
                        recovery.complete(UUID.fromString(fields.get("challengeId")), fields.get("otp"),
                                fields.get("password"), fields.get("confirmation")) ? 204 : 422, "")));
    }

    public int start() {
        server.start();
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange, String path, RateLimit limit, Set<String> keys, Action action)
            throws IOException {
        try (exchange) {
            if (!path.equals(exchange.getRequestURI().getRawPath()) || exchange.getRequestURI().getRawQuery() != null) {
                respond(exchange, new Reply(404, ""));
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                respond(exchange, new Reply(405, ""));
                return;
            }
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            if (contentType == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(contentType.split(";", 2)[0].strip())) {
                respond(exchange, new Reply(415, ""));
                return;
            }
            if (!limit.allow()) {
                exchange.getResponseHeaders().set("Retry-After", "60");
                respond(exchange, new Reply(429, ""));
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) {
                respond(exchange, new Reply(413, ""));
                return;
            }
            Reply reply;
            try {
                reply = action.run(parseForm(new String(body, StandardCharsets.UTF_8), keys));
            } catch (IllegalArgumentException exception) {
                reply = new Reply(400, "");
            } catch (SQLException | RuntimeException exception) {
                LOG.log(System.Logger.Level.WARNING, "Recovery request failed.");
                reply = new Reply(503, "");
            }
            respond(exchange, reply);
        }
    }

    private static Map<String, String> parseForm(String form, Set<String> keys) {
        Map<String, String> fields = new HashMap<>();
        for (String pair : form.split("&", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0) throw new IllegalArgumentException();
            String key = pair.substring(0, equals);
            if (!keys.contains(key) || fields.putIfAbsent(key,
                    URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8)) != null) {
                throw new IllegalArgumentException();
            }
        }
        if (!fields.keySet().equals(keys)) throw new IllegalArgumentException();
        return fields;
    }

    private static void respond(HttpExchange exchange, Reply reply) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) exchange.getResponseBody().write(bytes);
    }

    @Override public void close() {
        server.stop(0);
        workers.shutdownNow();
    }

    public static void main(String[] args) throws Exception {
        String encodedKey = System.getenv("BLUEMOON_RECOVERY_HMAC_KEY");
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encodedKey == null ? "" : encodedKey);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("BLUEMOON_RECOVERY_HMAC_KEY must contain at least 32 Base64-encoded bytes.");
        }
        if (key.length < 32) throw new IllegalStateException("BLUEMOON_RECOVERY_HMAC_KEY must contain at least 32 Base64-encoded bytes.");
        var sender = new TwilioSmsSender();
        var database = DatabaseProvider.INSTANCE.getDatabase();
        new DatabaseBootstrap(database).initialize();
        var recovery = new RecoveryService(database, key, sender);
        int port = Integer.parseInt(System.getenv().getOrDefault("BLUEMOON_RECOVERY_PORT", "8091"));
        var server = new RecoveryServer(port, recovery);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.close();
            recovery.close();
        }));
        LOG.log(System.Logger.Level.INFO, "Recovery listening on 127.0.0.1:" + server.start());
        new CountDownLatch(1).await();
    }

    private record Reply(int status, String body) {}

    @FunctionalInterface
    private interface Action {
        Reply run(Map<String, String> fields) throws SQLException;
    }

    private static final class RateLimit {
        private final int maxPerMinute;
        private long minuteStarted = System.nanoTime();
        private int used;

        RateLimit(int maxPerMinute) {
            this.maxPerMinute = maxPerMinute;
        }

        synchronized boolean allow() {
            long now = System.nanoTime();
            if (now - minuteStarted >= TimeUnit.MINUTES.toNanos(1)) {
                minuteStarted = now;
                used = 0;
            }
            if (used >= maxPerMinute) return false;
            used++;
            return true;
        }
    }
}
