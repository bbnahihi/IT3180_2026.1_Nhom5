package com.bluemoon.service;

import com.bluemoon.model.Domain.AccountSession;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class HouseholdServiceTest {
    private final HouseholdService service = new HouseholdService(null);

    @Test
    void roleAndSessionChecksPrecedeCredentialOrHouseholdLookups() {
        var admin = new AppUser(1, "admin", "QA", Role.ADMIN);
        var resident = new AppUser(2, "resident", "QA", Role.RESIDENT, 1L);
        var accountant = new AppUser(3, "accountant", "QA", Role.ACCOUNTANT);
        assertThrows(SecurityException.class, () -> service.candidates(accountant));
        assertThrows(SecurityException.class, () -> service.create(admin, 3, "", ""));
        assertThrows(SecurityException.class, () -> service.handover(resident, 1, 3, ""));
        assertThrows(SessionExpiredException.class, () -> service.handover(admin, 1, 3, ""));
        assertThrows(SessionExpiredException.class, () -> service.create(resident, 3, "", ""));
        var stale = new AppUser(2, "resident", "QA", Role.RESIDENT, 1L, null, null, new AccountSession(1, u -> false));
        assertThrows(SessionExpiredException.class, () -> service.candidates(stale));
        assertThrows(SessionExpiredException.class, () -> service.create(stale, 3, "", ""));
    }
}
