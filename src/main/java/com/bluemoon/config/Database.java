package com.bluemoon.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;

public final class Database {
    private final String url;
    private final String username;
    private final String password;

    public Database() {
        this(System.getenv());
    }

    Database(Map<String, String> env) {
        String profile = env.getOrDefault("BLUEMOON_PROFILE", "demo").strip();
        boolean production = "production".equalsIgnoreCase(profile);
        if (!production && !"demo".equalsIgnoreCase(profile)) {
            throw new IllegalStateException("BLUEMOON_PROFILE phải là demo hoặc production.");
        }
        url = setting(env, "BLUEMOON_DB_URL", production, "jdbc:mysql://localhost:3307/bluemoon");
        username = setting(env, "BLUEMOON_DB_USER", production, "bluemoon_app");
        password = setting(env, "BLUEMOON_DB_PASSWORD", production, "bluemoon_dev");
        if (production && (username.strip().equalsIgnoreCase("root") || password.equals("bluemoon_dev")
                || password.equals("bluemoon_root_dev") || Boolean.parseBoolean(env.get("BLUEMOON_DESKTOP_DEMO_OTP"))
                || Boolean.parseBoolean(env.get("BLUEMOON_WEB_DEMO_OTP")))) {
            throw new IllegalStateException("Cấu hình production không cho phép tài khoản root, mật khẩu mẫu hoặc OTP demo.");
        }
    }

    public Database(String url, String username, String password) {
        this.url = url;
        this.username = username;
        this.password = password;
    }

    public Connection openConnection() throws SQLException {
        var properties = new Properties();
        if (username != null) properties.setProperty("user", username);
        if (password != null) properties.setProperty("password", password);
        // Use Vietnam's offset so MySQL can set the session even without named time zone tables.
        properties.setProperty("connectionTimeZone", "+07:00");
        properties.setProperty("forceConnectionTimeZoneToSession", "true");
        return DriverManager.getConnection(url, properties);
    }

    private static String setting(Map<String, String> env, String name, boolean required, String fallback) {
        String value = env.get(name);
        if (value != null && !value.isBlank()) return value;
        if (required) throw new IllegalStateException("Thiếu cấu hình " + name);
        return fallback;
    }
}
