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
