package com.bluemoon.config;

/** Shares the application's database settings. Each transaction opens its own JDBC connection. */
public enum DatabaseProvider {
    INSTANCE;

    private Database database;

    public synchronized Database getDatabase() {
        if (database == null) database = new Database(System.getenv());
        return database;
    }
}
