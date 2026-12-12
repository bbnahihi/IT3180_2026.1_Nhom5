package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.CommunityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.LocalDate;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlCommunityTest {
    @Test @Timeout(60)
    void enforcesOwnershipReviewAndOneVotePerApartment() throws Exception {
        String url = System.getenv("BLUEMOON_IT_COMMUNITY_DB_URL");
        assumeTrue(url != null && url.endsWith("/community_qa"));
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var sql = connection.createStatement()) {
            assertEquals("community_qa", connection.getCatalog());
            try (var tables = sql.executeQuery("SHOW TABLES")) { assertFalse(tables.next()); }
            new DatabaseBootstrap(database).initialize();
            sql.executeUpdate("""
                    INSERT INTO apartments(id,code,household_code,area_m2,household_name,contact_phone,move_in_date)
                    VALUES (1,'A','A',50,'QA','000','2020-01-01'), (2,'B','B',50,'QA','000','2020-01-01')
                    """);
            sql.executeUpdate("""
                    INSERT INTO app_users(id,username,password_hash,display_name,role,apartment_id) VALUES
                    (1,'admin','unused','QA','ADMIN',NULL), (2,'r','unused','QA','RESIDENT',1),
                    (3,'other','unused','QA','RESIDENT',2), (4,'family','unused','QA','RESIDENT',1)
                    """);
            sql.executeUpdate("""
                    INSERT INTO resident_requests(id,apartment_id,reporter_name,category,subject,description,status,created_by)
                    VALUES (1,1,'QA','MAINTENANCE','Door','QA','RESOLVED',2),
                           (2,1,'QA','MAINTENANCE','Door','QA','RECEIVED',2),
                           (3,1,'QA','NOISE','Noise','QA','RESOLVED',2)
                    """);
            var admin = new AppUser(1, "admin", "QA", Role.ADMIN);
            var user = new AppUser(2, "r", "QA", Role.RESIDENT, 1L);
            var neighbor = new AppUser(3, "other", "QA", Role.RESIDENT, 2L);
            var family = new AppUser(4, "family", "QA", Role.RESIDENT, 1L);
            var service = new CommunityService(database);
            assertEquals(1, service.ratings(user).size());
            assertTrue(service.ratings(neighbor).isEmpty());
            assertTrue(service.ratings(family).isEmpty());
            assertThrows(IllegalStateException.class, () -> service.rate(family, 1, 4, ""));
            assertThrows(IllegalStateException.class, () -> service.rate(neighbor, 1, 4, ""));
            assertThrows(IllegalStateException.class, () -> service.rate(user, 2, 4, ""));
            assertThrows(IllegalStateException.class, () -> service.rate(user, 3, 4, ""));
            service.rate(user, 1, 5, " Tốt ");
            assertThrows(IllegalStateException.class, () -> service.rate(family, 1, 1, ""));
            assertEquals(5, service.ratings(admin).getFirst().stars());
            assertEquals("Tốt", service.ratings(user).getFirst().comment());

            var arrival = LocalDate.now().plusDays(2);
            service.registerGuest(user, "QA guest", arrival, arrival.plusDays(1));
            assertTrue(service.guests(neighbor).isEmpty());
            assertTrue(service.guests(family).isEmpty());
            var guest = service.guests(admin).getFirst();
            assertEquals("PENDING", guest.status());
            service.reviewGuest(admin, guest.id(), true);
            assertEquals("APPROVED", service.guests(user).getFirst().status());
            assertThrows(IllegalStateException.class, () -> service.reviewGuest(admin, guest.id(), false));
            service.registerGuest(neighbor, "QA two", arrival, arrival.plusDays(1));
            service.reviewGuest(admin, service.guests(neighbor).getFirst().id(), false);
            assertEquals("REJECTED", service.guests(neighbor).getFirst().status());

            service.createPoll(admin, "QA?", "A\r\nB\r\nC");
            var poll = service.polls(user).getFirst();
            assertEquals(3, poll.options().size());
            assertEquals(0, poll.total());
            service.createPoll(admin, "Other?", "Yes\nNo");
            long wrong = service.polls(admin).getFirst().options().getFirst().id();
            assertThrows(IllegalStateException.class, () -> service.vote(user, poll.id(), wrong));
            long choice = poll.options().getFirst().id();
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var first = pool.submit(() -> tryVote(service, user, poll.id(), choice));
                var second = pool.submit(() -> tryVote(service, family, poll.id(), choice));
                assertNotEquals(first.get(), second.get());
            }
            assertTrue(service.polls(family).getLast().voted());
            assertFalse(service.polls(neighbor).getLast().voted());
            service.closePoll(admin, poll.id());
            assertThrows(IllegalStateException.class, () -> service.vote(neighbor, poll.id(), choice));
            assertThrows(IllegalStateException.class, () -> service.closePoll(admin, poll.id()));
            var result = new CommunityService(database).polls(admin).getLast();
            assertTrue(result.closed());
            assertEquals(1, result.total());
            assertEquals(1, result.options().getFirst().votes());
            assertEquals(0, result.options().getLast().votes());
            sql.executeUpdate("UPDATE app_users SET active=FALSE WHERE id=2");
            assertThrows(SecurityException.class, () -> service.guests(user));
        }
    }

    private static boolean tryVote(CommunityService service, AppUser user, long poll, long choice) throws Exception {
        try {
            service.vote(user, poll, choice);
            return true;
        } catch (IllegalStateException duplicate) {
            return false;
        }
    }
}
