package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.recovery.RecoveryClient;
import com.bluemoon.recovery.RecoveryServer;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.AuthService;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlRecoveryTest {
    @Test
    void onlyVerifiedIdentityCanResetWithAnUnexpiredUnusedCode() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        Database database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        AppRepository repository = new AppRepository(database);
        AccountService accounts = new AccountService(repository);
        AuthService auth = new AuthService(repository);
        String tag = UUID.randomUUID().toString().replace("-", "");
        long suffix = Long.parseUnsignedLong(tag.substring(0, 10), 16);
        String nationalId = Long.toString(100_000_000_000L + suffix % 900_000_000_000L);
        String phone = "099" + Long.toString(10_000_000L + suffix % 10_000_000L).substring(1);
        String adminName = "otp-admin-" + tag;
        String residentName = "otp-resident-" + tag;
        String original = "Original123";
        String next = "Recovered456";
        String hash = BCrypt.hashpw(original, BCrypt.gensalt(4));
        long apartmentId = repository.listApartments().getFirst().id();
        var deliveries = new LinkedBlockingQueue<String>();
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        RecoveryService.SmsSender sender = (recipient, otp) -> deliveries.add(recipient + ":" + otp);
        try (var recovery = new RecoveryService(database, key, sender);
             var server = new RecoveryServer(0, recovery)) {
            var client = new RecoveryClient(java.net.URI.create("http://127.0.0.1:" + server.start()));
            repository.createUser(adminName, hash, "QA OTP administrator", Role.ADMIN);
            repository.createUser(residentName, hash, "QA OTP resident", Role.RESIDENT, apartmentId, null, phone);
            assertEquals(1, execute(database, """
                    INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                    VALUES (?, 'QA OTP resident', '1980-01-01', 'FEMALE', ?, 'OTHER', '2025-01-01')
                    """, apartmentId, nationalId));
            var admin = auth.login(adminName, original);
            var resident = auth.login(residentName, original);
            long userId = resident.id();
            assertFalse(recovery.complete(recovery.request(nationalId, phone), "000000", next, next));
            assertThrows(SecurityException.class, () -> accounts.verifyRecoveryPhone(resident, userId, nationalId, phone, original));
            assertThrows(IllegalArgumentException.class,
                    () -> accounts.verifyRecoveryPhone(admin, userId, nationalId, phone, "wrong"));
            accounts.verifyRecoveryPhone(admin, userId, nationalId, phone, original);
            assertFalse(recovery.complete(recovery.request("000000000000", phone), "000000", next, next));
            assertNull(deliveries.poll(200, TimeUnit.MILLISECONDS));

            UUID first = recovery.request(nationalId, phone);
            String otp = receiveCode(deliveries, phone);
            String wrong = otp.equals("000000") ? "111111" : "000000";
            assertNotEquals(first, recovery.request(nationalId, phone));
            assertNull(deliveries.poll(200, TimeUnit.MILLISECONDS));
            try (var restarted = new RecoveryService(database, key, sender)) {
                for (int attempt = 0; attempt < 5; attempt++) {
                    assertFalse(restarted.complete(first, wrong, next, next));
                }
                assertFalse(restarted.complete(first, otp, next, next));
            }
            assertNotNull(auth.login(residentName, original));

            expire(database, userId);
            UUID expired = recovery.request(nationalId, phone);
            String expiredOtp = receiveCode(deliveries, phone);
            expire(database, userId);
            assertFalse(recovery.complete(expired, expiredOtp, next, next));
            UUID fresh = client.request(nationalId, phone).get(4, TimeUnit.SECONDS);
            String freshOtp = receiveCode(deliveries, phone);
            var firstReset = client.complete(fresh, freshOtp, next, next);
            var secondReset = client.complete(fresh, freshOtp, next, next);
            assertNotEquals(firstReset.get(4, TimeUnit.SECONDS), secondReset.get(4, TimeUnit.SECONDS));
            assertNull(auth.login(residentName, original));
            assertEquals(userId, auth.login(residentName, next).id());
            var history = accounts.resetHistory(admin, userId);
            assertEquals(1, history.size());
            assertNull(history.getFirst().administrator());
            assertThrows(com.bluemoon.service.SessionExpiredException.class,
                    () -> new com.bluemoon.service.ApartmentService(repository).list(resident));

            expire(database, userId);
            UUID revoked = client.request(nationalId, phone).get(4, TimeUnit.SECONDS);
            String revokedOtp = receiveCode(deliveries, phone);
            accounts.revokeRecoveryPhone(admin, userId, original);
            assertFalse(client.complete(revoked, revokedOtp, original, original).get(4, TimeUnit.SECONDS));

            accounts.verifyRecoveryPhone(admin, userId, nationalId, phone, original);
            try (var demo = RecoveryService.localDemo(database)) {
                var local = RecoveryClient.localDemo(demo);
                UUID unknown = local.request(nationalId, "0990000000").get(4, TimeUnit.SECONDS);
                assertFalse(local.complete(unknown, "111111", original, original).get(4, TimeUnit.SECONDS));
                UUID challenge = local.request(nationalId, phone).get(4, TimeUnit.SECONDS);
                assertFalse(local.complete(challenge, "000000", original, original).get(4, TimeUnit.SECONDS));
                assertTrue(local.complete(challenge, "111111", original, original).get(4, TimeUnit.SECONDS));
                assertFalse(local.complete(challenge, "111111", next, next).get(4, TimeUnit.SECONDS));
                assertEquals(userId, auth.login(residentName, original).id());
                assertNull(deliveries.poll(200, TimeUnit.MILLISECONDS));
            }
            expire(database, userId);
            UUID beforeDeparture = recovery.request(nationalId, phone);
            String beforeDepartureOtp = receiveCode(deliveries, phone);
            long residentId = repository.listResidents(apartmentId).stream()
                    .filter(member -> nationalId.equals(member.nationalId())).findFirst().orElseThrow().id();
            new com.bluemoon.service.ResidentService(repository).recordDeparture(admin, apartmentId, residentId,
                    java.time.LocalDate.now(), null);
            assertFalse(recovery.complete(beforeDeparture, beforeDepartureOtp, original, original));
            expire(database, userId);
            recovery.request(nationalId, phone);
            assertNull(deliveries.poll(200, TimeUnit.MILLISECONDS));
            assertFalse(repository.listUserAccounts().stream().filter(account -> account.id() == userId)
                    .findFirst().orElseThrow().recoveryVerified());
        } finally {
            execute(database, "DELETE FROM app_users WHERE username IN (?, ?)", adminName, residentName);
            execute(database, "DELETE FROM residents WHERE national_id = ? AND full_name = 'QA OTP resident'", nationalId);
        }
    }

    private static String receiveCode(LinkedBlockingQueue<String> deliveries, String phone) throws InterruptedException {
        String delivery = deliveries.poll(3, TimeUnit.SECONDS);
        assertNotNull(delivery);
        assertTrue(delivery.matches(phone + ":[0-9]{6}"));
        return delivery.substring(phone.length() + 1);
    }

    private static void expire(Database database, long userId) throws Exception {
        assertEquals(1, execute(database, """
                UPDATE account_recovery SET requested_at = CURRENT_TIMESTAMP - INTERVAL 6 MINUTE WHERE user_id = ?
                """, userId));
    }

    private static int execute(Database database, String sql, Object... values) throws Exception {
        try (var connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement.executeUpdate();
        }
    }
}
