package com.bluemoon.web;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WebOriginTest {
    @Test void proxyRequiresExplicitHttpsOriginAndExactAuthority() {
        var proxy = new WebOrigin("https://demo.example.test:8443");
        assertTrue(proxy.acceptsHost("demo.example.test:8443", 8090, "https"));
        assertFalse(proxy.acceptsHost("demo.example.test:8443", 8090, null));
        assertFalse(proxy.acceptsHost("demo.example.test", 8090, "https"));
        assertFalse(proxy.acceptsHost("127.0.0.1:8090", 8090, "https"));
        assertTrue(proxy.acceptsPost("demo.example.test:8443", "https://demo.example.test:8443", "same-origin"));
        assertFalse(proxy.acceptsPost("demo.example.test:8443", "https://other.example.test", "same-site"));
        assertFalse(proxy.acceptsPost("demo.example.test:8443", null, null));
        assertFalse(proxy.acceptsPost("demo.example.test:8443", "https://demo.example.test:8443", "cross-site"));
        assertTrue(proxy.cookieFlags().contains("; Secure"));
        for (String invalid : List.of("http://example.test", "https://example.test/path", "https://example.test?q=1",
                "https://user@example.test", "https://example.test#anchor", "https://*.example.test", "https://example.test:99999")) {
            assertThrows(IllegalArgumentException.class, () -> new WebOrigin(invalid));
        }
    }

    @Test void localServerRemainsLoopbackOnly() {
        var local = new WebOrigin("");
        assertTrue(local.acceptsHost("localhost:8090", 8090, null));
        assertFalse(local.acceptsHost("other.test", 8090, "https"));
        assertTrue(local.acceptsPost("127.0.0.1:8090", "http://127.0.0.1:8090", "same-origin"));
        assertFalse(local.acceptsPost("localhost:8090", "http://localhost:8080", null));
        assertFalse(local.cookieFlags().contains("; Secure"));
    }

    @Test void tableRegionsHaveDistinctEscapedNames() {
        String markup = WebHtml.table("Thu & chi", List.of("Ngày"), List.of(List.of("2026")));
        assertTrue(markup.contains("aria-label=\"Thu &amp; chi\""));
        assertFalse(markup.contains("Bảng dữ liệu"));
        assertTrue(markup.contains("data-paginate"));
        assertFalse(WebHtml.fixedTable("Trang thu", List.of("Ngày"), List.of(List.of("2026"))).contains("data-paginate"));
    }
}
