package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AccountSession;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;

class CommunityServiceTest {
    private final CommunityService service = new CommunityService(new Database("jdbc:disabled:", "", ""));
    private final AppUser resident = new AppUser(1, "r", "R", Role.RESIDENT, 1L);
    private final AppUser admin = new AppUser(2, "a", "A", Role.ADMIN);
    private final LocalDate arrival = LocalDate.now().plusDays(2);

    @Test void deniesWrongRoleMissingApartmentAndExpiredSessionBeforeStorage() {
        assertThrows(SecurityException.class, () -> service.polls(new AppUser(3, "c", "C", Role.ACCOUNTANT)));
        assertThrows(SecurityException.class, () -> service.guests(null));
        assertThrows(SecurityException.class, () -> service.ratings(new AppUser(1, "r", "R", Role.RESIDENT)));
        assertThrows(SecurityException.class, () -> service.rate(admin, 1, 5, ""));
        assertThrows(SecurityException.class, () -> service.registerGuest(admin, "QA", arrival, arrival.plusDays(1)));
        assertThrows(SecurityException.class, () -> service.reviewGuest(resident, 1, true));
        assertThrows(SecurityException.class, () -> service.createPoll(resident, "QA?", "A\nB"));
        assertThrows(SecurityException.class, () -> service.closePoll(resident, 1));
        assertThrows(SecurityException.class, () -> service.vote(admin, 1, 1));
        var expired = new AppUser(1, "r", "R", Role.RESIDENT, 1L, null, null, new AccountSession(1, u -> false));
        assertThrows(SessionExpiredException.class, () -> service.vote(expired, 1, 1));
    }

    @Test void validatesStarsDatesAndDistinctPollOptionsBeforeStorage() {
        assertThrows(IllegalArgumentException.class, () -> service.rate(resident, 1, 0, ""));
        assertThrows(IllegalArgumentException.class, () -> service.rate(resident, 1, 6, ""));
        assertThrows(IllegalArgumentException.class, () -> service.rate(resident, 1, 5, "a".repeat(501)));
        assertThrows(IllegalArgumentException.class, () -> service.registerGuest(resident, " ", arrival, arrival.plusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> service.registerGuest(resident, "QA", arrival, arrival));
        assertThrows(IllegalArgumentException.class, () -> service.registerGuest(resident, "QA", null, arrival));
        assertThrows(IllegalArgumentException.class, () -> service.registerGuest(resident, "QA", arrival.minusDays(5), arrival));
        assertThrows(IllegalArgumentException.class, () -> service.createPoll(admin, " ", "A\nB"));
        assertThrows(IllegalArgumentException.class, () -> service.createPoll(admin, "QA?", " A\r\na "));
        assertThrows(IllegalArgumentException.class, () -> service.createPoll(admin, "QA?", "A"));
        assertThrows(IllegalArgumentException.class, () -> service.vote(resident, 1, 0));
    }
}
