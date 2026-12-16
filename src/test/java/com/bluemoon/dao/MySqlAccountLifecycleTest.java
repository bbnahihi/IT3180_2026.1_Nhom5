package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlAccountLifecycleTest {
    private static final String PASSWORD = "Original123";
    private static final String NEW_PASSWORD = "Replacement456";
    private final String adminName = "lifecycle-admin-" + UUID.randomUUID();
    private final String targetName = "lifecycle-target-" + UUID.randomUUID();
    private Database database;
    private AccountService accounts;
    private AuthService auth;
    private ApartmentService apartments;
    private AppUser admin;
    private AppUser target;

    @BeforeEach
    void createAccounts() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null);
        database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        var repository = new AppRepository(database);
        accounts = new AccountService(repository);
        auth = new AuthService(repository);
        apartments = new ApartmentService(repository);
        String hash = BCrypt.hashpw(PASSWORD, BCrypt.gensalt(4));
        repository.createUser(adminName, hash, "QA lifecycle admin", Role.ADMIN);
        repository.createUser(targetName, hash, "QA lifecycle accountant", Role.ACCOUNTANT);
        admin = auth.login(adminName, PASSWORD);
        target = auth.login(targetName, PASSWORD);
    }

    @AfterEach
    void removeAccounts() throws Exception {
        if (database == null) return;
        try (var connection = database.openConnection();
             var delete = connection.prepareStatement("DELETE FROM app_users WHERE username IN (?, ?)")) {
            delete.setString(1, adminName);
            delete.setString(2, targetName);
            delete.executeUpdate();
        }
    }

    @Test
    void adminCanUnlockLoginWithoutRevivingAnOldSession() throws Exception {
        assertThrows(SecurityException.class, () -> accounts.setActive(target, admin.id(), false, PASSWORD));
        assertThrows(IllegalArgumentException.class, () -> accounts.setActive(admin, admin.id(), false, PASSWORD));
        assertThrows(IllegalArgumentException.class, () -> accounts.setActive(admin, target.id(), false, "wrong"));
        assertNotNull(auth.login(targetName, PASSWORD));

        accounts.setActive(admin, target.id(), false, PASSWORD);
        assertNull(auth.login(targetName, PASSWORD));
        assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(target));

        accounts.setActive(admin, target.id(), true, PASSWORD);
        assertNotNull(auth.login(targetName, PASSWORD));
        assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(target));
    }

    @Test
    void administratorCanClearATemporaryLoginLock() throws Exception {
        for (int attempt = 0; attempt < 4; attempt++) assertNull(auth.login(targetName, "wrong"));
        assertThrows(com.bluemoon.service.AccountLockedException.class, () -> auth.login(targetName, "wrong"));
        assertThrows(com.bluemoon.service.AccountLockedException.class, () -> auth.login(targetName, PASSWORD));
        accounts.setActive(admin, target.id(), true, PASSWORD);
        assertNotNull(auth.login(targetName, PASSWORD));
    }

    @Test
    void roleChangeEnforcesTheResidentApartmentLinkAndExpiresThePreviousSession() throws Exception {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.changeRole(admin, target.id(), Role.RESIDENT, null, PASSWORD));
        assertThrows(IllegalArgumentException.class,
                () -> accounts.changeRole(admin, target.id(), Role.RESIDENT, Long.MAX_VALUE, PASSWORD));
        assertEquals(Role.ACCOUNTANT, auth.login(targetName, PASSWORD).role());

        long apartment = apartments.list(admin).stream().filter(item -> item.active()).findFirst().orElseThrow().id();
        accounts.changeRole(admin, target.id(), Role.RESIDENT, apartment, PASSWORD);
        var resident = auth.login(targetName, PASSWORD);
        assertEquals(Role.RESIDENT, resident.role());
        assertEquals(apartment, resident.apartmentId());
        assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(target));

        accounts.changeRole(admin, target.id(), Role.ACCOUNTANT, null, PASSWORD);
        assertNull(auth.login(targetName, PASSWORD).apartmentId());
        assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(resident));
    }

    @Test
    void lastDepartureRevokesTheHouseholdAccount() throws Exception {
        var repository = new AppRepository(database);
        var residents = new com.bluemoon.service.ResidentService(repository);
        try (var connection = database.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                    VALUES ('Q2997', 'HK-Q2997', 50, 'QA household', '0900000000', CURRENT_DATE)
                    """);
            try {
                long id = apartments.list(admin).stream().filter(a -> a.code().equals("Q2997")).findFirst().orElseThrow().id();
                sql.executeUpdate("""
                        INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, relationship, move_in_date)
                        VALUES (%d, 'QA An', '1990-01-01', 'MALE', 'OTHER', CURRENT_DATE),
                               (%d, 'QA Ba', '1990-01-01', 'MALE', 'OTHER', CURRENT_DATE)
                        """.formatted(id, id));
                accounts.changeRole(admin, target.id(), Role.RESIDENT, id, PASSWORD);
                var signedIn = auth.login(targetName, PASSWORD);
                var people = residents.list(admin, id);
                residents.recordDeparture(admin, id, people.getFirst().id(), java.time.LocalDate.now(com.bluemoon.model.Domain.VIETNAM), null);
                assertEquals(1, apartments.list(signedIn).size());
                residents.recordDeparture(admin, id, people.getLast().id(), java.time.LocalDate.now(com.bluemoon.model.Domain.VIETNAM), null);
                assertNull(auth.login(targetName, PASSWORD));
                assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(signedIn));
            } finally {
                sql.executeUpdate("DELETE FROM app_users WHERE id = " + target.id());
                sql.executeUpdate("DELETE FROM residents WHERE apartment_id = (SELECT id FROM apartments WHERE code = 'Q2997')");
                sql.executeUpdate("DELETE FROM apartments WHERE code = 'Q2997'");
            }
        }
    }

    @Test
    void databaseRejectsMissingApartmentsAndRoleMismatches() throws Exception {
        long home = apartments.list(admin).stream().filter(a -> a.active()).findFirst().orElseThrow().id();
        try (var connection = database.openConnection(); var update = connection.prepareStatement(
                "UPDATE app_users SET role = ?, apartment_id = ? WHERE id = ?")) {
            update.setLong(3, target.id());
            update.setString(1, "ADMIN");
            update.setLong(2, home);
            assertThrows(java.sql.SQLException.class, update::executeUpdate);
            update.setString(1, "RESIDENT");
            update.setNull(2, java.sql.Types.BIGINT);
            assertThrows(java.sql.SQLException.class, update::executeUpdate);
            update.setLong(2, Long.MAX_VALUE);
            assertThrows(java.sql.SQLException.class, update::executeUpdate);
        }
    }

    @Test
    void inactiveApartmentBlocksNewAccountsAndRevokesExistingAccessUntilExplicitUnlock() throws Exception {
        var repository = new AppRepository(database);
        String username = "new-" + targetName;
        var home = new com.bluemoon.model.Domain.Apartment(null, "Q2998", "HK-Q2998", java.math.BigDecimal.TEN,
                "Test household", "0900000000", java.time.LocalDate.now(),
                com.bluemoon.model.Domain.OccupancyStatus.OCCUPIED, true);
        apartments.save(admin, home);
        try {
            long id = apartments.list(admin).stream().filter(a -> home.code().equals(a.code())).findFirst().orElseThrow().id();
            accounts.changeRole(admin, target.id(), Role.RESIDENT, id, PASSWORD);
            var signedIn = auth.login(targetName, PASSWORD);
            assertNotNull(signedIn);
            apartments.save(admin, new com.bluemoon.model.Domain.Apartment(id, home.code(), home.householdCode(),
                    home.areaM2(), home.householdName(), home.contactPhone(), home.moveInDate(), home.occupancyStatus(), false));
            assertNull(auth.login(targetName, PASSWORD));
            assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(signedIn));
            assertThrows(IllegalArgumentException.class, () -> accounts.setActive(admin, target.id(), true, PASSWORD));
            assertThrows(IllegalArgumentException.class, () -> accounts.create(admin, username, "New resident",
                    Role.RESIDENT, id, PASSWORD, PASSWORD));
            assertThrows(IllegalArgumentException.class, () -> repository.createUser(username, "unused", "New resident",
                    Role.RESIDENT, Long.MAX_VALUE));
            apartments.save(admin, new com.bluemoon.model.Domain.Apartment(id, home.code(), home.householdCode(),
                    home.areaM2(), home.householdName(), home.contactPhone(), home.moveInDate(), home.occupancyStatus(), true));
            assertNull(auth.login(targetName, PASSWORD));
            accounts.setActive(admin, target.id(), true, PASSWORD);
            assertNotNull(auth.login(targetName, PASSWORD));
            assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(signedIn));
        } finally {
            try (var connection = database.openConnection(); var delete = connection.prepareStatement(
                    "DELETE FROM app_users WHERE username IN (?, ?)"); var cleanup = connection.prepareStatement(
                    "DELETE FROM apartments WHERE code = ?")) {
                delete.setString(1, targetName);
                delete.setString(2, username);
                delete.executeUpdate();
                cleanup.setString(1, home.code());
                cleanup.executeUpdate();
            }
        }
    }

    @Test
    void resetHistoryShowsVietnamTimeAcrossMidnight() throws Exception {
        var instant = java.time.Instant.parse("2026-12-15T18:12:26Z");
        try (var connection = database.openConnection(); var insert = connection.prepareStatement(
                "INSERT INTO password_reset_events(user_id, reset_at) VALUES (?, FROM_UNIXTIME(?))")) {
            insert.setLong(1, target.id());
            insert.setLong(2, instant.getEpochSecond());
            insert.executeUpdate();
        }
        assertEquals(java.time.LocalDateTime.of(2026, 12, 16, 1, 12, 26),
                accounts.resetHistory(admin, target.id()).getFirst().resetAt());
    }

    @Test
    void successfulAdministratorResetAppearsInHistoryAndExpiresTheOldSession() throws Exception {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.resetPassword(admin, target.id(), "wrong", NEW_PASSWORD, NEW_PASSWORD));
        assertTrue(accounts.resetHistory(admin, target.id()).isEmpty());
        assertThrows(SecurityException.class, () -> accounts.resetHistory(target, target.id()));

        accounts.resetPassword(admin, target.id(), PASSWORD, NEW_PASSWORD, NEW_PASSWORD);
        var entry = accounts.resetHistory(admin, target.id()).getFirst();
        assertEquals(adminName, entry.administrator());
        assertNotNull(entry.resetAt());
        assertEquals(1, accounts.resetHistory(admin, target.id()).size());
        assertNull(auth.login(targetName, PASSWORD));
        assertNotNull(auth.login(targetName, NEW_PASSWORD));
        assertThrows(com.bluemoon.service.SessionExpiredException.class, () -> apartments.list(target));
    }
}
