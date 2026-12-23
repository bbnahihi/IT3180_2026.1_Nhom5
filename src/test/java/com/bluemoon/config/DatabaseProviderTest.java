package com.bluemoon.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseProviderTest {
    @Test
    void concurrentCallersShareOneDefaultDatabase() throws Exception {
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = IntStream.range(0, 32).mapToObj(i -> pool.submit(() -> {
                gate.await();
                return DatabaseProvider.INSTANCE.getDatabase();
            })).toList();
            gate.countDown();
            Database shared = calls.getFirst().get();
            assertNotNull(shared);
            for (var call : calls) assertSame(shared, call.get());
            assertNotSame(shared, new Database(java.util.Map.of()));
            assertSame(shared, DatabaseProvider.INSTANCE.getDatabase());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "BLUEMOON_ISOLATED_UI", matches = "true")
    void sharingSettingsDoesNotShareTransactions() throws Exception {
        assertEquals(System.getenv("BLUEMOON_IT_DB_URL"), System.getenv("BLUEMOON_DB_URL"));
        assertTrue(System.getenv("BLUEMOON_DB_URL").startsWith("jdbc:mysql://127.0.0.1:"));
        var database = DatabaseProvider.INSTANCE.getDatabase();
        try (var second = database.openConnection()) {
            try (var first = database.openConnection()) {
                assertNotSame(first, second);
                first.setAutoCommit(false);
                assertTrue(second.getAutoCommit());
            }
            assertTrue(second.isValid(2));
        }
    }
}
