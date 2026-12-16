package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthorizationTest {
    private final AppUser admin = new AppUser(1, "admin", "Admin", Role.ADMIN);
    private final AppUser accountant = new AppUser(2, "le.thu.ngan", "Kế toán", Role.ACCOUNTANT);
    private final AppUser resident = new AppUser(3, "nguyen.minh.an", "Người dùng", Role.RESIDENT, 1L);
    private final AppUser unassigned = new AppUser(5, "unassigned", "QA", Role.RESIDENT);

    @Test
    void periodListRequiresARoleAndAnApartmentForResidents() throws Exception {
        var billing = new BillingService(null);
        var missingRole = new AppUser(4, "unknown", "QA", null);
        assertThrows(SecurityException.class, () -> billing.list(missingRole));
        assertTrue(billing.list(unassigned).isEmpty());
    }

    @Test
    void residentsCannotChangePeriodLocksOrReadTheStaffAuditTrail() {
        var billing = new BillingService(null);
        var start = LocalDate.of(2026, 1, 1);
        var period = new BillingPeriod(1, 2026, 1, start, start.plusDays(10), 1, java.math.BigDecimal.TEN);
        assertThrows(SecurityException.class, () -> billing.changeLock(resident, period, true, false, "QA"));
        assertThrows(SecurityException.class, () -> billing.changeLock(resident, period, true, true, "QA"));
        assertThrows(SecurityException.class, () -> billing.changeLock(resident, period, false, false, "QA"));
        assertThrows(SecurityException.class, () -> billing.history(resident, 1));
    }

    @Test
    void onlyAdministratorsCanManageOtherAccountsAndRecoveryContacts() {
        var accounts = new AccountService(null);
        for (AppUser other : new AppUser[] {accountant, resident}) {
            assertThrows(SecurityException.class, () -> accounts.create(other, "qa-user", "QA", Role.ADMIN, "", ""));
            assertThrows(SecurityException.class, () -> accounts.setActive(other, 4, false, ""));
            assertThrows(SecurityException.class, () -> accounts.changeRole(other, 4, Role.ADMIN, null, ""));
            assertThrows(SecurityException.class, () -> accounts.verifyRecoveryPhone(other, 4, "", "", ""));
            assertThrows(SecurityException.class, () -> accounts.revokeRecoveryPhone(other, 4, ""));
            assertThrows(SecurityException.class, () -> accounts.resetHistory(other, 4));
        }
    }

    @Test
    void transferSubmissionAndReviewAreSeparatePermissions() {
        var transfers = new TransferService(null);
        for (AppUser staff : new AppUser[] {admin, accountant}) {
            assertThrows(SecurityException.class, () -> transfers.submit(staff, 1, java.math.BigDecimal.TEN,
                    "QA", LocalDate.now(), "QA-TRANSFER"));
        }
        for (AppUser other : new AppUser[] {admin, resident}) {
            assertThrows(SecurityException.class, () -> transfers.confirm(other, 1));
            assertThrows(SecurityException.class, () -> transfers.reject(other, 1, "QA"));
        }
    }

    @Test
    void accountantCannotChangeApartment() {
        assertThrows(SecurityException.class, () -> new ApartmentService(null).save(accountant, null));
    }

    @Test
    void onlyAccountantsCanPreviewSupplementOrDeletePeriods() {
        var billing = new BillingService(null);
        var first = LocalDate.of(2026, 12, 1);
        for (var user : java.util.List.of(admin, resident)) {
            assertThrows(SecurityException.class, () -> billing.preview(user, 2026, 12, first, first.plusDays(15)));
            assertThrows(SecurityException.class, () -> billing.previewSupplement(user, 1));
            assertThrows(SecurityException.class, () -> billing.supplement(user, 1, "preview"));
            assertThrows(SecurityException.class, () -> billing.deleteUnpaid(user, 1, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> billing.supplement(accountant, 1, ""));
    }

    @Test
    void accountantCanIssuePeriods() {
        assertThrows(IllegalArgumentException.class, () -> new BillingService(null).issue(accountant, 2026, 13,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
    }

    @Test
    void staffCanManageFeeCatalog() {
        var fees = new FeeService(null);
        for (AppUser staff : new AppUser[] {admin, accountant}) {
            assertThrows(IllegalArgumentException.class, () -> fees.create(staff, "", "",
                    CalculationBasis.PER_M2, null, null));
            assertThrows(IllegalArgumentException.class, () -> fees.addRate(staff, 1, null, null));
        }
    }

    @Test
    void administratorCannotRecordPaymentsOrIssuePeriods() {
        assertThrows(SecurityException.class, () -> new CollectionService(null).recordPayment(admin, 1,
                java.math.BigDecimal.ONE, "Admin", LocalDate.now(), PaymentMethod.CASH, null, null));
        assertThrows(SecurityException.class, () -> new BillingService(null).issue(admin, 2026, 10,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
    }

    @Test
    void accountantCannotManageResidentRequestsOrVehicles() {
        assertThrows(SecurityException.class, () -> new ResidentRequestService(null).list(accountant));
        assertThrows(SecurityException.class, () -> new ResidentRequestService(null).save(accountant, null));
        assertThrows(SecurityException.class, () -> new VehicleService(null).list(accountant));
    }

    @Test
    void onlyAccountantCanManageUtilityBills() {
        var utilities = new UtilityService(null);
        assertThrows(IllegalArgumentException.class, () -> utilities.save(accountant, null));
        assertThrows(IllegalArgumentException.class, () -> utilities.delete(accountant, 0));
        for (AppUser other : new AppUser[] {admin, resident}) {
            assertThrows(SecurityException.class, () -> utilities.list(other));
            assertThrows(SecurityException.class, () -> utilities.save(other, null));
            assertThrows(SecurityException.class, () -> utilities.delete(other, 0));
        }
    }

    @Test
    void onlyAccountantsCanWriteContributionCampaignsAndReceipts() {
        var contributions = new ContributionService(null);
        var fees = new FeeService(null);
        for (AppUser other : new AppUser[] {admin, resident}) {
            assertThrows(SecurityException.class, () -> contributions.record(other, null));
            assertThrows(SecurityException.class, () -> fees.createContributionCampaign(other, null, null, null, null));
            assertThrows(SecurityException.class, () -> fees.setCampaignActive(other, 1, false));
            assertThrows(SecurityException.class, () -> fees.setCampaignActive(other, 1, true));
        }
        assertThrows(SecurityException.class, () -> fees.listContributionFunds(resident));
    }

    @Test
    void contributionCampaignRequiresAnOrderedDateRange() {
        var fees = new FeeService(null);
        var start = LocalDate.of(2026, 1, 2);
        assertThrows(IllegalArgumentException.class, () ->
                fees.createContributionCampaign(accountant, "FUND", "Quỹ thiện nguyện", start, null));
        assertThrows(IllegalArgumentException.class, () ->
                fees.createContributionCampaign(accountant, "FUND", "Quỹ thiện nguyện", start, start.minusDays(1)));
    }

    @Test
    void zeroDoesNotCreateAContributionReceipt() {
        var receipt = new com.bluemoon.model.Domain.Contribution(1, 1, java.math.BigDecimal.ZERO,
                LocalDate.now(), PaymentMethod.CASH, null, null);
        assertThrows(IllegalArgumentException.class, () -> new ContributionService(null).record(accountant, receipt));
    }

    @Test
    void invoicePaymentDetailsRequireAResidentApartment() throws Exception {
        var collections = new CollectionService(null);
        assertThrows(SecurityException.class, () -> collections.paymentsForCharge(null, 1));
        assertThrows(SecurityException.class, () -> collections.paymentsForCharge(accountant, 1));
        assertThrows(IllegalArgumentException.class, () -> collections.paymentsForCharge(resident, 0));
        assertTrue(collections.paymentsForCharge(unassigned, 1).isEmpty());
    }

    @Test
    void residentCannotReadAnotherApartmentsRosterOrInvoice() throws Exception {
        assertThrows(SecurityException.class, () -> new ResidentService(null).list(resident, 2));
        assertTrue(new CollectionService(null).chargesForApartment(resident, 1, 2).isEmpty());
    }

    @Test
    void passwordResetRequiresAnAdministrator() {
        var accounts = new AccountService(null);
        assertThrows(SecurityException.class, () -> accounts.resetPassword(null, 2, "Admin1234", "Recovered123", "Recovered123"));
        assertThrows(SecurityException.class, () -> accounts.resetPassword(accountant, 3, "Accountant123", "Recovered123", "Recovered123"));
        assertThrows(SecurityException.class, () -> accounts.resetPassword(resident, 2, "Resident123", "Recovered123", "Recovered123"));
    }

    @Test
    void residentCannotManageAccountsBillingOrFeeCatalog() {
        assertThrows(SecurityException.class, () -> new AccountService(null).list(resident));
        assertThrows(SecurityException.class, () -> new BillingService(null).issue(resident, 2026, 10,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)));
        var fees = new FeeService(null);
        assertThrows(SecurityException.class, () -> fees.list(resident));
        assertThrows(SecurityException.class, () -> fees.create(resident, "", "", CalculationBasis.PER_M2, null, null));
        assertThrows(SecurityException.class, () -> fees.addRate(resident, 1, null, null));
        assertThrows(SecurityException.class, () -> fees.setActive(resident, 1, false));
    }
}
