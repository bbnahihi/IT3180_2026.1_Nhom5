package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.*;
import com.bluemoon.recovery.RecoveryService;
import com.bluemoon.service.*;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlHouseholdTest {
    @Test
    void personalAccessAndHandover() throws Exception {
        String url = System.getenv("BLUEMOON_IT_HOUSEHOLD_DB_URL");
        assumeTrue(url != null && url.split("\\?", 2)[0].endsWith("/household_qa"));
        var db = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        new DatabaseBootstrap(db).initialize();
        var repo = new AppRepository(db);
        var auth = new AuthService(repo);
        var household = new HouseholdService(db);
        String password = UUID.randomUUID().toString();
        String hash = BCrypt.hashpw(password, BCrypt.gensalt(4));
        try (var connection = db.openConnection(); var sql = connection.createStatement()) {
            try (var result = sql.executeQuery("SELECT DATABASE()")) {
                assertTrue(result.next());
                assertEquals("household_qa", result.getString(1));
            }
            sql.executeUpdate("""
                    INSERT INTO apartments(id, code, household_code, area_m2, household_name, contact_phone, move_in_date)
                    VALUES (1,'A101','QA1',50,'First','0900000011',CURRENT_DATE), (2,'B101','QA2',50,'Second','0900000021',CURRENT_DATE)
                    """);
            sql.executeUpdate("""
                    INSERT INTO residents(id, apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                    VALUES (11,1,'First','1980-01-01','MALE','100000011','HEAD',CURRENT_DATE),
                           (12,1,'Next','1981-01-01','FEMALE','100000012','OTHER',CURRENT_DATE),
                           (13,1,'Leaving','1990-01-01','MALE','100000013','OTHER',CURRENT_DATE),
                           (21,2,'Second','1980-01-01','MALE','100000021','HEAD',CURRENT_DATE),
                           (22,2,'Other','1990-01-01','MALE','100000022','OTHER',CURRENT_DATE)
                    """);
            repo.createUser("qa-admin", hash, "Admin", Role.ADMIN);
            repo.createUser("qa-head", hash, "First", Role.RESIDENT, 1L, null, "0900000011");
            repo.createUser("qa-other", hash, "Second", Role.RESIDENT, 2L, null, "0900000021");
            var admin = auth.login("qa-admin", password);
            var head = auth.login("qa-head", password);
            var other = auth.login("qa-other", password);
            assertTrue(household.candidates(head).isEmpty());
            assertThrows(SecurityException.class, () -> household.create(head, 12, "0900000012", password));
            repo.verifyRecoveryPhone(head.id(), "100000011", "0900000011");
            repo.verifyRecoveryPhone(other.id(), "100000021", "0900000021");
            assertEquals(2, household.candidates(head).size());
            assertThrows(IllegalArgumentException.class, () -> household.create(head, 22, "0900000022", password));
            assertThrows(IllegalArgumentException.class, () -> household.create(head, 12, "0900000012", "bad"));
            household.create(head, 12, "0900000012", password);
            assertThrows(IllegalArgumentException.class, () -> household.create(head, 12, "0900000014", password));
            var memberId = repo.listUserAccounts().stream().filter(u -> "0900000012".equals(u.phone())).findFirst().orElseThrow().id();
            assertThrows(IllegalArgumentException.class, () -> repo.verifyRecoveryPhone(memberId, "100000013", "0900000012"));
            repo.verifyRecoveryPhone(memberId, "100000012", "0900000012");
            String ownPassword = UUID.randomUUID().toString();
            try (var recovery = RecoveryService.localDemo(db)) {
                assertTrue(recovery.complete(recovery.request("100000012", "0900000012"), "111111", ownPassword, ownPassword));
            }
            var member = auth.login("0900000012", ownPassword);
            assertEquals(Role.RESIDENT, member.role());
            assertEquals(1L, member.apartmentId());
            assertThrows(SecurityException.class, () -> household.create(member, 13, "0900000013", ownPassword));
            assertThrows(SecurityException.class, () -> household.handover(head, 1, 12, password));
            assertThrows(IllegalArgumentException.class, () -> household.handover(admin, 2, 12, password));
            var requests = new ResidentRequestService(repo);
            requests.save(head, new ResidentRequestInput(null, 1, null, RequestCategory.OTHER, "Private", "QA", RequestStatus.RECEIVED, null, 0));
            assertTrue(requests.list(member).isEmpty());
            assertEquals(1, requests.list(head).size());
            var directory = new ResidentService(repo);
            assertEquals(java.util.List.of(12L), directory.list(member, 1).stream().map(Resident::id).toList());
            assertTrue(directory.search(member, "100000011").isEmpty());
            assertThrows(IllegalArgumentException.class, () -> repo.changeUserRole(admin, memberId, Role.ADMIN, null));
            sql.executeUpdate("INSERT INTO fee_types(id, code, name, required, calculation_basis) VALUES (1,'TEST','Fee',1,'FIXED')");
            sql.executeUpdate("INSERT INTO billing_periods(id, period_year, period_month, issue_date, due_date, created_by) "
                    + "VALUES (1,2026,1,CURRENT_DATE,CURRENT_DATE," + admin.id() + ")");
            sql.executeUpdate("""
                    INSERT INTO charges(id, billing_period_id, apartment_id, fee_type_id, household_name_snapshot,
                                        calculation_basis_snapshot, quantity_snapshot, unit_price_snapshot, amount)
                    VALUES (1,1,1,1,'First','FIXED',1,100,100)
                    """);
            sql.executeUpdate("""
                    INSERT INTO payments(charge_id, payer_name, recorded_at, amount, applied_amount, method, recorded_by)
                    VALUES (1,'First',CURRENT_TIMESTAMP,30,30,'CASH',%d)
                    """.formatted(admin.id()));
            var billing = new BillingService(repo);
            var ownPeriod = billing.list(member).getFirst();
            assertEquals(1, ownPeriod.chargeCount());
            assertEquals(100, ownPeriod.totalAmount().intValueExact());
            var unbilled = billing.list(other).getFirst();
            assertEquals(ownPeriod.id(), unbilled.id());
            assertEquals(0, unbilled.chargeCount());
            assertEquals(0, unbilled.totalAmount().signum());
            assertEquals(100, billing.list(admin).getFirst().totalAmount().intValueExact());
            var fees = new CollectionService(repo);
            var notices = new ResidentNoticeService(new ResidentNoticeRepository(db));
            assertEquals(1, fees.payments(head, "First").size());
            assertEquals(1, notices.list(member).size());
            household.create(head, 13, "0900000013", password);
            long leaving = repo.listUserAccounts().stream().filter(u -> "0900000013".equals(u.phone())).findFirst().orElseThrow().id();
            repo.verifyRecoveryPhone(leaving, "100000013", "0900000013");
            repo.updatePassword(leaving, hash);
            var departed = auth.login("0900000013", password);
            new ResidentService(repo).recordDeparture(admin, 1, 13, LocalDate.now(com.bluemoon.model.Domain.VIETNAM), null);
            assertThrows(SessionExpiredException.class, () -> AccessRules.requireSignedIn(departed));
            assertNull(auth.login("0900000013", password));
            assertThrows(IllegalArgumentException.class, () -> household.create(head, 13, "0900000014", password));
            assertThrows(IllegalArgumentException.class, () -> household.handover(admin, 1, 12, "bad"));
            sql.executeUpdate("""
                    INSERT INTO transfer_submissions(charge_id,submitted_by,payer_name,transferred_on,amount,reference)
                    VALUES (1,%d,'First',CURRENT_DATE,20,'QA-OLD')
                    """.formatted(head.id()));
            assertTrue(new TransferRepository(db).list(member).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> household.handover(admin, 1, 12, password));
            sql.executeUpdate("""
                    UPDATE transfer_submissions SET status='REJECTED', reviewed_at=CURRENT_TIMESTAMP,
                           reviewed_by=%d, review_note='QA' WHERE reference='QA-OLD'
                    """.formatted(admin.id()));
            sql.executeUpdate("INSERT INTO fee_types(id,code,name,required,calculation_basis) VALUES (2,'FUND','Fund',0,'VOLUNTARY')");
            var contributions = new ContributionService(repo);
            repo.recordContribution(new Contribution(2, 1, java.math.BigDecimal.TEN, LocalDate.now(),
                    PaymentMethod.CASH, null, "Before"), admin.id());
            assertEquals("Before", contributions.list(head).getFirst().note());
            assertTrue(contributions.list(other).isEmpty());
            AccessRules.requireSignedIn(head);
            household.handover(admin, 1, 12, password);
            assertThrows(SessionExpiredException.class, () -> AccessRules.requireSignedIn(head));
            assertThrows(SessionExpiredException.class, () -> AccessRules.requireSignedIn(member));
            assertThrows(SessionExpiredException.class, () -> billing.list(member));
            assertNull(auth.login("qa-head", password));
            assertNull(auth.login("0900000012", password));
            assertThrows(IllegalArgumentException.class, () -> repo.setUserActive(admin, head.id(), true));
            var next = auth.login("0900000012", ownPassword);
            assertEquals(memberId, next.id());
            assertTrue(requests.list(next).isEmpty());
            assertEquals(1, requests.list(admin).size());
            assertTrue(contributions.list(next).isEmpty());
            repo.recordContribution(new Contribution(2, 1, java.math.BigDecimal.ONE, LocalDate.now(),
                    PaymentMethod.CASH, null, "After"), admin.id());
            assertEquals(java.util.List.of("After"), contributions.list(next).stream().map(ContributionRecord::note).toList());
            assertEquals(2, contributions.list(admin).size());
            assertTrue(fees.payments(next, "").isEmpty());
            assertTrue(fees.paymentsForCharge(next, 1).isEmpty());
            assertTrue(notices.list(next).isEmpty());
            assertEquals(1, fees.payments(admin, "First").size());
            assertTrue(fees.charges(next, 1L, "First").isEmpty());
            var balance = fees.charges(next, 1L, "").getFirst();
            assertEquals("Next", balance.householdName());
            assertEquals(70, balance.balance().intValueExact());
            sql.executeUpdate("""
                    INSERT INTO payments(charge_id, payer_name, recorded_at, amount, applied_amount, method, recorded_by)
                    VALUES (1,'Next',CURRENT_TIMESTAMP,20,20,'CASH',%d)
                    """.formatted(admin.id()));
            assertEquals(1, fees.payments(next, "").size());
            assertEquals("Next", fees.payments(next, "").getFirst().householdName());
            assertTrue(repo.listResidents(1).stream().anyMatch(r -> r.id() == 12 && r.relationship() == HouseholdRelationship.HEAD));
            AccessRules.requireSignedIn(other);
            try (var result = sql.executeQuery("SELECT previous_head_id, new_head_id, changed_by FROM household_handovers")) {
                assertTrue(result.next());
                assertEquals(11, result.getLong(1));
                assertEquals(12, result.getLong(2));
                assertEquals(admin.id(), result.getLong(3));
                assertFalse(result.next());
            }
        }
    }
}
