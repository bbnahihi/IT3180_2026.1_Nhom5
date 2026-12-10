package com.bluemoon.config;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseProfileTest {
    @Test
    void productionRejectsDemoSettingsBeforeConnecting() {
        var env = new HashMap<String, String>();
        assertDoesNotThrow(() -> new Database(env));
        env.put("BLUEMOON_PROFILE", "production");
        assertThrows(IllegalStateException.class, () -> new Database(env));
        env.put("BLUEMOON_DB_URL", "jdbc:mysql://db.invalid/bluemoon");
        env.put("BLUEMOON_DB_USER", "operator");
        env.put("BLUEMOON_DB_PASSWORD", "bluemoon_dev");
        assertThrows(IllegalStateException.class, () -> new Database(env));
        env.put("BLUEMOON_DB_PASSWORD", java.util.UUID.randomUUID().toString());
        assertDoesNotThrow(() -> new Database(env));
        env.put("BLUEMOON_WEB_DEMO_OTP", "true");
        assertThrows(IllegalStateException.class, () -> new Database(env));
        env.remove("BLUEMOON_WEB_DEMO_OTP");
        env.put("BLUEMOON_DB_USER", "root");
        assertThrows(IllegalStateException.class, () -> new Database(env));
        assertThrows(IllegalStateException.class, () -> new Database(Map.of("BLUEMOON_PROFILE", "prodution")));
    }
}
