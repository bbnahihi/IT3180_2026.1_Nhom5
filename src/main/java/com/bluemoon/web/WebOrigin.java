package com.bluemoon.web;

import java.net.URI;

/** A single configured authority behind the TLS proxy, or the local development listener. */
record WebOrigin(String origin) {
    WebOrigin {
        origin = origin.strip();
        if (!origin.isEmpty()) {
            URI uri = URI.create(origin);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getPort() == 0 || uri.getPort() > 65535
                    || !origin.equalsIgnoreCase("https://" + uri.getRawAuthority())
                    || uri.getRawAuthority().endsWith(":")) {
                throw new IllegalArgumentException("BLUEMOON_WEB_ORIGIN cần dạng https://ten-mien, không kèm đường dẫn.");
            }
            if (uri.getPort() == 443) origin = "https://" + uri.getHost();
        }
    }

    boolean proxied() { return !origin.isEmpty(); }

    boolean acceptsHost(String host, int port, String proto) {
        if (proxied()) return "https".equalsIgnoreCase(proto) && origin.equalsIgnoreCase("https://" + host);
        return ("127.0.0.1:" + port).equals(host) || ("localhost:" + port).equalsIgnoreCase(host)
                || port == 80 && ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host));
    }

    boolean acceptsPost(String host, String source, String site) {
        if ("cross-site".equalsIgnoreCase(site)) return false;
        if (proxied()) return origin.equalsIgnoreCase(source);
        return source == null || source.equalsIgnoreCase("http://" + host);
    }

    String cookieFlags() {
        return "; Path=/; HttpOnly; SameSite=Strict" + (proxied() ? "; Secure" : "");
    }
}
