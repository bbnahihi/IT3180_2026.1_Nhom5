package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentReceipt;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.ResidentRequest;
import com.bluemoon.model.Domain.ResidentRequestInput;
import com.bluemoon.model.Domain.RequestCategory;
import com.bluemoon.model.Domain.RequestStatus;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UtilityBillInput;
import com.bluemoon.model.Domain.UtilityType;
import com.bluemoon.model.Domain.Vehicle;
import com.bluemoon.model.Domain.VehicleType;
import com.bluemoon.service.AccountLockedException;
import com.bluemoon.service.AccountService;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.AuthService;
import com.bluemoon.service.ContributionService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.DashboardService;
import com.bluemoon.service.FeeService;
import com.bluemoon.service.HouseholdHeadExistsException;
import com.bluemoon.service.ResidentService;
import com.bluemoon.service.ResidentRequestService;
import com.bluemoon.service.UtilityService;
import com.bluemoon.service.VehicleService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MySqlBillingFlowTest {
    @Test
    void existingDatabaseRateAndDuplicatePaymentRegression() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        Assumptions.assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null,
                "Explicit opt-in required for the existing database regression.");
        Database database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        AppRepository repository = new AppRepository(database);
        long admin = userId(database, "admin");
        long accountantId = userId(database, "le.thu.ngan");
        long fee = feeId(database, "SERVICE");
        LocalDate midmonth = LocalDate.of(2099, 3, 15);
        String reference = "QA-REGRESSION-209903-A101";
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            for (String sql : List.of(
                    "SELECT COUNT(*) FROM billing_periods WHERE period_year=2099 AND period_month=3",
                    "SELECT COUNT(*) FROM fee_rates WHERE fee_type_id=" + fee + " AND effective_from='2099-03-15'",
                    "SELECT COUNT(*) FROM apartment_credits WHERE remaining_amount > 0",
                    "SELECT COUNT(*) FROM utility_bills WHERE period_year=2099 AND period_month=3",
                    "SELECT COUNT(*) FROM payments WHERE reference='" + reference + "'")) {
                try (ResultSet result = statement.executeQuery(sql)) {
                    result.next();
                    if (result.getInt(1) != 0) throw new IllegalStateException("Test precondition failed: " + sql);
                }
            }
        }
        boolean rateAdded = false;
        Long periodId = null;
        try {
            addRate(database, fee, new BigDecimal("12000"), midmonth, admin);
            rateAdded = true;
            var period = repository.issuePeriod(2099, 3, LocalDate.of(2099, 3, 20), LocalDate.of(2099, 3, 31), admin);
            periodId = period.id();
            var charge = repository.listCharges(period.id(), "A101").stream()
                    .filter(item -> item.apartmentCode().equals("A101") && item.feeName().equals("Phí dịch vụ"))
                    .findFirst().orElseThrow();
            assertEquals(0, charge.unitPrice().compareTo(new BigDecimal("10000")));
            assertEquals(new BigDecimal("480000"), charge.amount());
            AppUser accountant = new AppUser(accountantId, "le.thu.ngan", "Kế toán", Role.ACCOUNTANT);
            CollectionService service = new CollectionService(repository);
            var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            var ready = new java.util.concurrent.CountDownLatch(1);
            try {
                java.util.concurrent.Callable<Boolean> request = () -> {
                    ready.await();
                    try {
                        service.recordPayment(accountant, charge.id(), new BigDecimal("100000"), "QA",
                                LocalDate.now(), PaymentMethod.BANK_TRANSFER, reference, null);
                        return true;
                    } catch (IllegalArgumentException | SQLException expectedDuplicate) {
                        return false;
                    }
                };
                var first = pool.submit(request);
                var second = pool.submit(request);
                ready.countDown();
                assertEquals(1, (first.get() ? 1 : 0) + (second.get() ? 1 : 0));
                assertEquals(1, repository.listPayments(reference).size());
                IllegalArgumentException duplicate = assertThrows(IllegalArgumentException.class, () ->
                        service.recordPayment(accountant, charge.id(), new BigDecimal("100000"), "QA",
                                LocalDate.now(), PaymentMethod.BANK_TRANSFER, reference, null));
                assertTrue(duplicate.getMessage().contains("đã được ghi nhận"));
                assertThrows(IllegalArgumentException.class, () -> service.recordPayment(accountant, charge.id(),
                        new BigDecimal("100000"), "QA", LocalDate.now(), PaymentMethod.CASH, " ", null));
            } finally {
                pool.shutdownNow();
            }
        } finally {
            try (Connection connection = database.openConnection()) {
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM payments WHERE reference = ?")) {
                    delete.setString(1, reference);
                    delete.executeUpdate();
                }
                if (periodId != null) {
                    try (PreparedStatement delete = connection.prepareStatement("DELETE FROM charges WHERE billing_period_id = ?")) {
                        delete.setLong(1, periodId);
                        delete.executeUpdate();
                    }
                    try (PreparedStatement delete = connection.prepareStatement("DELETE FROM billing_periods WHERE id = ?")) {
                        delete.setLong(1, periodId);
                        delete.executeUpdate();
                    }
                }
            }
            if (rateAdded) removeRate(database, fee, midmonth);
        }
    }

    @Test
    void existingDatabaseAdministratorAssistedPasswordReset() throws Exception {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        Assumptions.assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null,
                "Explicit opt-in required for the existing database regression.");
        Database database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        AppRepository repository = new AppRepository(database);
        AuthService auth = new AuthService(repository);
        String username = "reset-admin-check-" + java.util.UUID.randomUUID();
        String password = "TestAdmin123";
        repository.createUser(username, org.mindrot.jbcrypt.BCrypt.hashpw(password, org.mindrot.jbcrypt.BCrypt.gensalt(10)),
                "Quản trị kiểm thử", Role.ADMIN);
        try {
            AppUser admin = auth.login(username, password);
            assertNotNull(admin);
            verifyAccountManagement(database, repository, auth, admin, password);
        } finally {
            try (Connection connection = database.openConnection();
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM app_users WHERE username = ?")) {
                delete.setString(1, username);
                delete.executeUpdate();
            }
        }
    }

    @Test
    void migratesPaymentReceiptsAndAppliesHouseholdCredits() throws Exception {
        String url = System.getenv("BLUEMOON_IT_BILLING_DB_URL");
        if (url == null && !Boolean.parseBoolean(System.getenv("BLUEMOON_IT_EXISTING_DB"))) {
            url = System.getenv("BLUEMOON_IT_DB_URL");
        }
        Assumptions.assumeTrue(url != null && !url.isBlank(), "Set BLUEMOON_IT_BILLING_DB_URL to a disposable, empty schema.");
        Database database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var statement = connection.createStatement();
             var tables = statement.executeQuery("SHOW TABLES")) {
            assertTrue(!tables.next(), "Billing migration requires an empty schema.");
        }
        boolean legacy = Boolean.parseBoolean(System.getenv("BLUEMOON_IT_DB_LEGACY"));
        if (legacy) createLegacyApartments(database);
        new DatabaseBootstrap(database).initialize();
        AppRepository repository = new AppRepository(database);
        AccountService accounts = new AccountService(repository);
        if (legacy) {
            assertEquals(3, repository.listApartments().size());
            assertEquals(0, residentCount(repository));
            assertTrue(repository.listFeeTypes().isEmpty());
            assertTrue(!repository.hasUsers());
            assertEquals("ADMIN", accounts.createInitialAdmin("admin", "Quản trị", "admin123", "admin123")
                    .role().name());
            return;
        }
        assertTrue(repository.listApartments().isEmpty());
        assertTrue(repository.listFeeTypes().isEmpty());
        assertTrue(!repository.hasUsers());
        new DatabaseBootstrap(database).initialize();
        assertTrue(repository.listApartments().isEmpty());
        assertTrue(repository.listFeeTypes().isEmpty());
        assertTrue(!repository.hasUsers());
        assertThrows(IllegalArgumentException.class, () -> accounts.createInitialAdmin(
                "admin", "Quản trị", "short", "short"));
        AppUser initialAdmin = accounts.createInitialAdmin("admin", "Quản trị BlueMoon", "admin123", "admin123");
        assertTrue(repository.hasUsers());
        assertThrows(IllegalStateException.class, () -> accounts.createInitialAdmin(
                "second-admin", "Tài khoản khác", "password123", "password123"));
        accounts.create(initialAdmin, "le.thu.ngan", "Kế toán BlueMoon", Role.ACCOUNTANT,
                "accountant123", "accountant123");
        var emptySummary = new DashboardService(repository).summary(initialAdmin);
        assertEquals("Chưa phát hành", emptySummary.period());
        assertEquals(BigDecimal.ZERO, emptySummary.totalAmount());
        assertEquals(0, emptySummary.apartmentCount());
        createBillingFixture(database, initialAdmin.id());
        var firstApartment = repository.listApartments().getFirst();
        assertEquals(1, firstApartment.floor());
        assertEquals(8, repository.listApartments().size());
        assertEquals(18, residentCount(repository));
        long adminId = userId(database, "admin");
        long accountantId = userId(database, "le.thu.ngan");
        long serviceFeeId = feeId(database, "SERVICE");
        String contributionCode = "FUND_IT_CHECK";
        String campaignCode = "CAMPAIGN_IT_CHECK";
        removeFee(database, contributionCode);
        removeFee(database, campaignCode);
        LocalDate laterRateDate = LocalDate.of(2098, 1, 15);
        String plateSuffix = "%05d".formatted(System.currentTimeMillis() % 100_000);
        String motorcyclePlate = "30A-" + plateSuffix;
        String carPlate = "30B-" + plateSuffix;
        removePeriod(database, 2097, 12);
        removePeriod(database, 2098, 2);
        removePeriod(database, 2098, 1);
        removeUtilityBill(database, 2098, 1, firstApartment.id());
        removeVehicles(database, motorcyclePlate, carPlate);
        removeRate(database, serviceFeeId, laterRateDate);
        addRate(database, serviceFeeId, new BigDecimal("9999"), laterRateDate, adminId);

        try {
            AuthService auth = new AuthService(repository);
            AppUser admin = auth.login("admin", "admin123");
            assertEquals("ADMIN", admin.role().name());
            assertNull(auth.login("admin", "wrong-password"));
            verifyAccountManagement(database, repository, auth, admin, "admin123");
            verifyApartmentManagement(database, repository, admin);
            verifyResidentManagement(database, repository, admin);
            verifyResidentRequestManagement(database, repository, admin);
            FeeService fees = new FeeService(repository);
            assertEquals(2, fees.list(admin).stream().filter(fee -> fee.required() && fee.active()).count());
            assertTrue(fees.list(admin).stream().filter(fee -> fee.required() && fee.active())
                    .allMatch(fee -> fee.code().equals("SERVICE") || fee.code().equals("MANAGEMENT")));
            AppUser accountant = new AppUser(accountantId, "le.thu.ngan", "Kế toán", Role.ACCOUNTANT);
            fees.create(accountant, contributionCode, "Quỹ kiểm tra", false,
                    CalculationBasis.VOLUNTARY, null, null);
            long contributionFeeId = feeId(database, contributionCode);
            var apartment = repository.listApartments().getFirst();
            ContributionService contributions = new ContributionService(repository);
            Contribution contribution = new Contribution(contributionFeeId, apartment.id(),
                    new BigDecimal("50000"), LocalDate.now(), PaymentMethod.CASH, "FUND-001", null);
            fees.setActive(accountant, contributionFeeId, false);
            assertThrows(IllegalArgumentException.class, () -> contributions.record(accountant, contribution));
            fees.setActive(accountant, contributionFeeId, true);
            contributions.record(accountant, contribution);
            var legacyFund = fees.listContributionFunds(admin).stream()
                    .filter(fund -> fund.feeTypeId() == contributionFeeId).findFirst().orElseThrow();
            assertTrue(legacyFund.legacy());
            assertEquals(new BigDecimal("50000"), contributions.list(admin, legacyFund.feeTypeId()).getFirst().amount());

            LocalDate closing = LocalDate.now().minusDays(1);
            LocalDate opening = closing.minusDays(1);
            fees.createContributionCampaign(accountant, campaignCode, "Quỹ kiểm tra", opening, closing);
            var campaign = fees.listContributionFunds(admin).stream()
                    .filter(fund -> fund.code().equals(campaignCode)).findFirst().orElseThrow();
            assertEquals(opening, campaign.startDate());
            assertEquals(closing, campaign.endDate());
            assertTrue(contributions.list(admin, campaign.feeTypeId()).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> fees.setActive(admin, campaign.feeTypeId(), false));
            for (LocalDate outside : List.of(opening.minusDays(1), closing.plusDays(1))) {
                assertThrows(IllegalArgumentException.class, () -> contributions.record(accountant,
                        new Contribution(campaign.feeTypeId(), apartment.id(), BigDecimal.ONE,
                                outside, PaymentMethod.CASH, null, null)));
            }
            contributions.record(accountant, new Contribution(campaign.feeTypeId(), apartment.id(),
                    new BigDecimal("17500"), opening, PaymentMethod.CASH, null, null));
            contributions.record(accountant, new Contribution(campaign.feeTypeId(), repository.listApartments().get(1).id(),
                    new BigDecimal("9500"), closing, PaymentMethod.CASH, null, null));
            var receiptsForCampaign = contributions.list(admin, campaign.feeTypeId());
            assertEquals(List.of(new BigDecimal("9500"), new BigDecimal("17500")),
                    receiptsForCampaign.stream().map(row -> row.amount()).toList());
            var residentReader = new AppUser(100, "resident-check", "Cư dân", Role.RESIDENT, apartment.id());
            assertEquals(List.of(new BigDecimal("17500")), contributions.list(residentReader, campaign.feeTypeId())
                    .stream().map(row -> row.amount()).toList());
            UtilityService utilities = new UtilityService(repository);
            utilities.save(accountant, new UtilityBillInput(null, 2098, 1, apartment.id(), UtilityType.ELECTRICITY,
                    new BigDecimal("350000"), "EVN", "EVN-2098-A101"));
            UtilityBillInput savedBill = utilities.list(accountant).stream()
                    .filter(bill -> bill.year() == 2098 && bill.month() == 1 && bill.apartmentId() == apartment.id())
                    .map(bill -> new UtilityBillInput(bill.id(), bill.year(), bill.month(), bill.apartmentId(),
                            bill.type(), bill.amount(), bill.provider(), bill.reference()))
                    .findFirst().orElseThrow();
            assertEquals(new BigDecimal("350000"), savedBill.amount());
            VehicleService vehicles = new VehicleService(repository);
            vehicles.register(admin, apartment.id(), VehicleType.MOTORCYCLE, motorcyclePlate);
            vehicles.register(admin, apartment.id(), VehicleType.CAR, carPlate);
            List<Vehicle> testVehicles = vehicles.list(admin).stream()
                    .filter(vehicle -> vehicle.licensePlate().equals(motorcyclePlate)
                            || vehicle.licensePlate().equals(carPlate)).toList();
            assertEquals(2, testVehicles.size());
            assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, apartment.id(),
                    VehicleType.CAR, motorcyclePlate));
            assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, apartment.id(),
                    VehicleType.MOTORCYCLE, "biển số sai"));
            // Enable optional fee types for this billing fixture.
            fees.setActive(admin, feeId(database, "SANITATION"), true);
            fees.setActive(admin, feeId(database, "MOTORCYCLE_PARKING"), true);
            fees.setActive(admin, feeId(database, "CAR_PARKING"), true);
            var period = repository.issuePeriod(2098, 1, LocalDate.of(2098, 1, 20),
                    LocalDate.of(2098, 1, 31), adminId);
            assertEquals(41, period.chargeCount());
            assertEquals(new BigDecimal("11889750"), period.totalAmount());
            assertTrue(utilities.list(accountant).stream().anyMatch(bill -> bill.id() == savedBill.id() && bill.issued()));
            assertThrows(SQLException.class, () -> utilities.save(accountant, new UtilityBillInput(savedBill.id(),
                    savedBill.year(), savedBill.month(), savedBill.apartmentId(), savedBill.type(),
                    new BigDecimal("360000"), savedBill.provider(), savedBill.reference())));
            var initialDebts = repository.listHouseholdDebts(period.id());
            assertEquals(8, initialDebts.size());
            var firstDebt = initialDebts.stream().filter(debt -> debt.apartmentCode().equals("A101"))
                    .findFirst().orElseThrow();
            assertEquals(1, firstDebt.floor());
            assertEquals(3, firstDebt.residentCount());
            assertEquals(new BigDecimal("2454000"), firstDebt.totalDue());
            assertEquals("UNPAID", firstDebt.status().name());
            CollectionService collections = new CollectionService(repository);
            assertEquals(8, collections.debts(admin, period.id(), 1, 1, null).size());
            var onFloor = new CollectionService.DebtFilter(period.id(), 1, 1, null, "",
                    CollectionService.DebtAge.ALL, period.dueDate());
            var middle = collections.debtPage(admin, onFloor, 1, 3);
            assertEquals(initialDebts.subList(3, 6), middle.rows());
            assertEquals(8, middle.summary().total());
            assertEquals(0, period.totalAmount().compareTo(middle.summary().totalDue()));
            assertEquals(0, period.totalAmount().compareTo(middle.summary().balance()));
            assertEquals(0, middle.summary().paid().signum());
            assertEquals(initialDebts.subList(6, 8), collections.debtPage(admin, onFloor, 2, 3).rows());
            assertEquals(initialDebts, collections.exportDebts(admin, onFloor));
            assertTrue(collections.debts(admin, period.id(), 2, 3, null).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> collections.debts(admin, period.id(), 10, 5, null));
            assertThrows(SQLException.class, () -> repository.issuePeriod(2098, 1,
                    LocalDate.of(2098, 1, 1), LocalDate.of(2098, 1, 31), adminId));

            ChargeSummary serviceCharge = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> "Phí dịch vụ".equals(charge.feeName())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("10000.00"), serviceCharge.unitPrice());
            assertEquals(new BigDecimal("480000"), serviceCharge.amount());
            ChargeSummary sanitationCharge = repository.listCharges(period.id(), "A102").stream()
                    .filter(charge -> "Phí vệ sinh".equals(charge.feeName())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("12000"), sanitationCharge.amount());
            assertEquals("UNPAID", sanitationCharge.status().name());
            ChargeSummary electricityCharge = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> "Tiền điện".equals(charge.feeName())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("350000"), electricityCharge.amount());
            assertEquals(CalculationBasis.EXTERNAL_BILL, electricityCharge.basis());
            ChargeSummary motorcycleCharge = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> "Phí gửi xe máy".equals(charge.feeName())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("70000"), motorcycleCharge.amount());
            ChargeSummary carCharge = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> "Phí gửi ô tô".equals(charge.feeName())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("1200000"), carCharge.amount());
            for (Vehicle vehicle : testVehicles) vehicles.deactivate(admin, vehicle.id());
            assertTrue(vehicles.list(admin).stream().filter(vehicle -> testVehicles.stream()
                    .anyMatch(testVehicle -> testVehicle.id() == vehicle.id())).noneMatch(Vehicle::active));
            assertEquals(new BigDecimal("70000"), repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> "Phí gửi xe máy".equals(charge.feeName())).findFirst().orElseThrow().amount());
            var dashboard = new DashboardService(repository).summary(admin);
            assertEquals("01/2098", dashboard.period());
            assertEquals(new BigDecimal("11889750"), dashboard.totalAmount());
            assertEquals(8, dashboard.apartmentCount());
            simulateLegacyPayment(database, serviceCharge.id(), LocalDate.now().minusDays(1),
                    new BigDecimal("100000"), accountantId);
            new DatabaseBootstrap(database).initialize();
            var legacyBike = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> charge.id() == motorcycleCharge.id()).findFirst().orElseThrow();
            assertNull(legacyBike.vehicleDays());
            assertEquals(motorcycleCharge.amount(), legacyBike.amount());
            assertTrue(hasCheckConstraint(database, "payments", "chk_payment_applied"));
            var migratedReceipt = repository.listPayments("A101").getFirst();
            assertEquals("Chưa ghi nhận", migratedReceipt.payerName());
            assertEquals(new BigDecimal("100000"), migratedReceipt.appliedAmount());
            assertEquals(LocalDate.now().minusDays(1), migratedReceipt.paidAt().toLocalDate());
            ChargeSummary updated = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> charge.id() == serviceCharge.id()).findFirst().orElseThrow();
            assertEquals(new BigDecimal("380000"), updated.balance());
            assertEquals("PARTIALLY_PAID", updated.status().name());
            var updatedDebt = repository.listHouseholdDebts(period.id()).stream()
                    .filter(debt -> debt.apartmentCode().equals("A101")).findFirst().orElseThrow();
            assertEquals(new BigDecimal("100000"), updatedDebt.paid());
            assertEquals(new BigDecimal("2354000"), updatedDebt.balance());
            assertEquals("PARTIALLY_PAID", updatedDebt.status().name());
            assertNotNull(updatedDebt.lastPaidAt());
            var partial = new CollectionService.DebtFilter(period.id(), 1, 1,
                    com.bluemoon.model.Domain.ChargeStatus.PARTIALLY_PAID, " a10 ",
                    CollectionService.DebtAge.OVERDUE, period.dueDate().plusDays(1));
            var partialPage = collections.debtPage(admin, partial, 0, 1);
            assertEquals(1, partialPage.summary().total());
            assertEquals(1, partialPage.summary().outstanding());
            assertEquals(updatedDebt, partialPage.rows().getFirst());
            assertEquals(0, updatedDebt.balance().compareTo(partialPage.summary().balance()));
            PaymentReceipt receipt = collections.recordPayment(accountant, serviceCharge.id(),
                    new BigDecimal("600000"), "Nguyễn An", LocalDate.now(), PaymentMethod.BANK_TRANSFER,
                    "BM-2098-A101", null);
            assertEquals(new BigDecimal("600000"), receipt.received());
            assertEquals(new BigDecimal("380000"), receipt.applied());
            assertEquals(new BigDecimal("220000"), receipt.credit());
            assertThrows(IllegalArgumentException.class, () -> collections.recordPayment(accountant,
                    serviceCharge.id(), BigDecimal.ONE, "Nguyễn An", LocalDate.now().plusDays(1),
                    PaymentMethod.CASH, null, null));
            ChargeSummary paid = repository.listCharges(period.id(), "A101").stream()
                    .filter(charge -> charge.id() == serviceCharge.id()).findFirst().orElseThrow();
            assertEquals(BigDecimal.ZERO, paid.balance());
            assertEquals("PAID", paid.status().name());
            var currentDebt = repository.listHouseholdDebts(period.id()).stream()
                    .filter(debt -> debt.apartmentCode().equals("A101")).findFirst().orElseThrow();
            assertEquals(new BigDecimal("480000"), currentDebt.paid());
            assertEquals(new BigDecimal("220000"), currentDebt.creditBalance());
            var receipts = repository.listPayments("A101");
            assertEquals(2, receipts.size());
            assertEquals("Nguyễn An", receipts.getFirst().payerName());
            assertEquals(new BigDecimal("600000"), receipts.getFirst().amount());
            assertEquals(new BigDecimal("380000"), receipts.getFirst().appliedAmount());
            assertEquals(LocalDate.now(), receipts.getFirst().paidAt().toLocalDate());
            assertEquals("Chưa ghi nhận", receipts.getLast().payerName());
            var resident = new AppUser(100, "resident-a101", "Cư dân A101", Role.RESIDENT, serviceCharge.apartmentId());
            var outsideResident = new AppUser(101, "resident-a102", "Cư dân A102", Role.RESIDENT, sanitationCharge.apartmentId());
            var activity = collections.paymentsForCharge(resident, serviceCharge.id());
            assertEquals(List.of(receipts.getFirst().id(), receipts.getLast().id()),
                    activity.stream().map(payment -> payment.receiptId()).toList());
            assertEquals("BM-2098-A101", activity.getFirst().reference());
            assertEquals(new BigDecimal("380000"), activity.getFirst().appliedAmount());
            assertTrue(collections.paymentsForCharge(resident, motorcycleCharge.id()).isEmpty());
            assertTrue(collections.paymentsForCharge(resident, electricityCharge.id()).isEmpty());
            assertTrue(collections.paymentsForCharge(outsideResident, serviceCharge.id()).isEmpty());
            var paidDashboard = new DashboardService(repository).summary(admin);
            assertEquals(new BigDecimal("480000"), paidDashboard.paidAmount());
            assertEquals(new BigDecimal("11409750"), paidDashboard.balance());

            var previousPeriod = repository.issuePeriod(2097, 12, LocalDate.of(2097, 12, 20),
                    LocalDate.of(2097, 12, 31), adminId);
            var previousDebt = repository.listHouseholdDebts(previousPeriod.id()).stream()
                    .filter(debt -> debt.apartmentCode().equals("A101")).findFirst().orElseThrow();
            assertEquals(BigDecimal.ZERO, previousDebt.paid());
            assertEquals(previousDebt.totalDue(), previousDebt.balance());
            assertEquals(new BigDecimal("220000"), previousDebt.creditBalance());

            // The first credit must be spent before the larger one, whose surplus stays with A102.
            var sources = repository.listCharges(period.id(), "A102").stream().filter(c -> c.balance().signum() > 0).toList();
            collections.recordPayment(accountant, sources.get(0).id(), sources.get(0).balance().add(BigDecimal.ONE),
                    "QA", LocalDate.now(), PaymentMethod.CASH, "QA-FIRST", null);
            var surplus = BigDecimal.valueOf(10_000_000);
            collections.recordPayment(accountant, sources.get(1).id(), sources.get(1).balance().add(surplus),
                    "QA", LocalDate.now(), PaymentMethod.CASH, "QA-SECOND", null);
            var followingPeriod = repository.issuePeriod(2098, 2, LocalDate.of(2098, 2, 20),
                    LocalDate.of(2098, 2, 28), adminId);
            var debts = repository.listHouseholdDebts(followingPeriod.id());
            var second = debts.stream().filter(d -> d.apartmentCode().equals("A102")).findFirst().orElseThrow();
            assertEquals(second.totalDue(), second.paid());
            assertEquals(surplus.add(BigDecimal.ONE).subtract(second.totalDue()), second.creditBalance());
            assertTrue(debts.stream().filter(d -> !d.apartmentCode().equals("A102") && !d.apartmentCode().equals("A101"))
                    .allMatch(d -> d.paid().signum() == 0));
            var firstDue = repository.listCharges(followingPeriod.id(), "A102").stream().filter(c -> c.amount().signum() > 0)
                    .min(java.util.Comparator.comparingLong(ChargeSummary::id)).orElseThrow();
            assertTrue(collections.paymentsForCharge(outsideResident, firstDue.id()).stream()
                    .anyMatch(a -> "QA-FIRST".equals(a.reference()) && a.appliedAmount().equals(BigDecimal.ONE)));
            var followingDebt = debts.stream()
                    .filter(debt -> debt.apartmentCode().equals("A101")).findFirst().orElseThrow();
            assertEquals(new BigDecimal("220000"), followingDebt.paid());
            assertEquals(followingDebt.totalDue().subtract(new BigDecimal("220000")), followingDebt.balance());
            assertEquals(BigDecimal.ZERO, followingDebt.creditBalance());
            var creditedCharges = collections.charges(resident, followingPeriod.id(), "").stream()
                    .filter(item -> item.paid().signum() > 0).toList();
            assertTrue(!creditedCharges.isEmpty());
            for (ChargeSummary credited : creditedCharges) {
                var credit = collections.paymentsForCharge(resident, credited.id()).getFirst();
                assertTrue(credit.fromCredit());
                assertEquals(receipts.getFirst().id(), credit.receiptId());
                assertEquals(credited.paid(), credit.appliedAmount());
            }
        } finally {
            removePeriod(database, 2097, 12);
            removePeriod(database, 2098, 2);
            removePeriod(database, 2098, 1);
            removeUtilityBill(database, 2098, 1, firstApartment.id());
            removeVehicles(database, motorcyclePlate, carPlate);
            setFeeActive(database, "SANITATION", false);
            setFeeActive(database, "MOTORCYCLE_PARKING", false);
            setFeeActive(database, "CAR_PARKING", false);
            removeRate(database, serviceFeeId, laterRateDate);
            removeFee(database, contributionCode);
            removeFee(database, campaignCode);
        }
    }

    private static void verifyApartmentManagement(Database database, AppRepository repository, AppUser admin) throws Exception {
        ApartmentService apartments = new ApartmentService(repository);
        Apartment apartment = new Apartment(null, "P0508", "HK-0508", new BigDecimal("80.25"),
                "Nguyễn Thị An", "0900000508", LocalDate.now().minusDays(1), OccupancyStatus.VACANT, true,
                null, "  Sảnh Đông P  ");
        try {
            apartments.save(admin, apartment);
            Apartment saved = repository.listApartments().stream().filter(value -> value.code().equals("P0508"))
                    .findFirst().orElseThrow();
            assertEquals(5, saved.floor());
            assertEquals("HK-0508", saved.householdCode());
            assertEquals("Sảnh Đông P", saved.location());
            apartments.save(admin, new Apartment(saved.id(), saved.code(), saved.householdCode(), saved.areaM2(),
                    saved.householdName(), saved.contactPhone(), saved.moveInDate(), saved.occupancyStatus(), true));
            assertEquals("Sảnh Đông P", new ResidentService(repository).search(admin, "sanh dong p").getFirst()
                    .apartment().location());
            for (String invalid : java.util.List.of("x".repeat(256), "Tòa A\nTầng 5")) {
                assertThrows(IllegalArgumentException.class, () -> apartments.save(admin, new Apartment(saved.id(),
                        saved.code(), saved.householdCode(), saved.areaM2(), saved.householdName(), saved.contactPhone(),
                        saved.moveInDate(), saved.occupancyStatus(), true, null, invalid)));
            }
            assertEquals(OccupancyStatus.VACANT, saved.occupancyStatus());
            assertThrows(IllegalArgumentException.class, () -> apartments.save(admin,
                    new Apartment(null, "P0509", "HK-0508", BigDecimal.ONE, "Trần Văn A", "0900000509",
                            LocalDate.now(), OccupancyStatus.OCCUPIED, true)));
            assertThrows(IllegalArgumentException.class, () -> apartments.save(admin,
                    new Apartment(null, "P0001", "HK-0001", BigDecimal.ONE, "Trần Văn A", "0900000001",
                            LocalDate.now(), OccupancyStatus.OCCUPIED, true)));
        } finally {
            try (Connection connection = database.openConnection();
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM apartments WHERE code = 'P0508'")) {
                delete.executeUpdate();
            }
        }
    }

    private static void createLegacyApartments(Database database) throws SQLException {
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE apartments (
                        id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                        code VARCHAR(20) NOT NULL UNIQUE,
                        area_m2 DECIMAL(10, 2) NOT NULL,
                        household_name VARCHAR(120) NOT NULL,
                        contact_phone VARCHAR(32) NOT NULL,
                        active BOOLEAN NOT NULL DEFAULT TRUE,
                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                        CONSTRAINT chk_apartment_area CHECK (area_m2 > 0)
                    )
                    """);
            statement.executeUpdate("INSERT INTO apartments(code, area_m2, household_name, contact_phone) VALUES "
                    + "('A101', 65.00, 'Nguyễn Minh An', '0900000101'), "
                    + "('A102', 78.50, 'Trần Gia Bảo', '0900000102'), "
                    + "('A103', 92.00, 'Lê Thu Hà', '0900000103')");
        }
    }

    private static void createBillingFixture(Database database, long adminId) throws SQLException {
        Object[][] apartments = {
                {"A101", "HK-000101", "48.00", "Nguyễn Minh An", "0900000101"},
                {"A102", "HK-000102", "52.50", "Trần Gia Bảo", "0900000102"},
                {"A103", "HK-000103", "65.00", "Lê Thu Hà", "0900000103"},
                {"A104", "HK-000104", "70.00", "Phạm Quốc Huy", "0900000104"},
                {"A105", "HK-000105", "78.50", "Đỗ Mai Anh", "0900000105"},
                {"A106", "HK-000106", "86.25", "Vũ Hoàng Nam", "0900000106"},
                {"A107", "HK-000107", "92.00", "Nguyễn Lan Chi", "0900000107"},
                {"A108", "HK-000108", "105.50", "Bùi Đức Long", "0900000108"}
        };
        try (Connection connection = database.openConnection();
             PreparedStatement insert = connection.prepareStatement("""
                     INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                     VALUES (?, ?, ?, ?, ?, '2020-01-01')
                     """)) {
            for (Object[] apartment : apartments) {
                for (int index = 0; index < apartment.length; index++) insert.setObject(index + 1, apartment[index]);
                insert.executeUpdate();
            }
        }

        Object[][] residents = {
                {"A101", "Nguyễn Minh An", "1985-03-12", "MALE", "001085000101", "HEAD", "2021-08-01"},
                {"A101", "Phạm Ngọc Mai", "1987-09-24", "FEMALE", "001087000102", "WIFE", "2021-08-01"},
                {"A101", "Nguyễn Minh Khôi", "2015-06-18", "MALE", "015115000103", "CHILD", "2021-08-01"},
                {"A102", "Trần Gia Bảo", "1979-01-30", "MALE", "001079000201", "HEAD", "2022-02-15"},
                {"A102", "Lê Thanh Hương", "1982-11-07", "FEMALE", "001082000202", "WIFE", "2022-02-15"},
                {"A103", "Lê Thu Hà", "1990-04-22", "FEMALE", "001090000301", "HEAD", "2022-05-20"},
                {"A103", "Lê Minh Quân", "1960-12-03", "MALE", "001060000302", "PARENT", "2022-05-20"},
                {"A104", "Phạm Quốc Huy", "1988-07-11", "MALE", "001088000401", "HEAD", "2023-01-10"},
                {"A104", "Đặng Ngọc Linh", "1991-02-16", "FEMALE", "001091000402", "WIFE", "2023-01-10"},
                {"A104", "Phạm Gia Minh", "2018-10-29", "MALE", "018118000403", "CHILD", "2023-01-10"},
                {"A105", "Đỗ Mai Anh", "1986-05-09", "FEMALE", "001086000501", "HEAD", "2021-11-03"},
                {"A105", "Đỗ Khánh Ngân", "2012-08-21", "FEMALE", "012112000502", "CHILD", "2021-11-03"},
                {"A106", "Vũ Hoàng Nam", "1983-10-14", "MALE", "001083000601", "HEAD", "2024-03-12"},
                {"A106", "Nguyễn Hải Yến", "1985-08-05", "FEMALE", "001085000602", "WIFE", "2024-03-12"},
                {"A107", "Nguyễn Lan Chi", "1994-06-27", "FEMALE", "001094000701", "HEAD", "2024-06-01"},
                {"A107", "Nguyễn Văn Lâm", "1965-03-15", "MALE", "001065000702", "PARENT", "2024-06-01"},
                {"A108", "Bùi Đức Long", "1976-09-19", "MALE", "001076000801", "HEAD", "2022-09-18"},
                {"A108", "Bùi Đức Anh", "2004-01-08", "MALE", "004104000802", "TENANT", "2024-09-01"}
        };
        try (Connection connection = database.openConnection();
             PreparedStatement insert = connection.prepareStatement("""
                     INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                     SELECT id, ?, ?, ?, ?, ?, ? FROM apartments WHERE code = ?
                     """)) {
            for (Object[] resident : residents) {
                for (int index = 1; index < resident.length; index++) insert.setObject(index, resident[index]);
                insert.setObject(7, resident[0]);
                assertEquals(1, insert.executeUpdate());
            }
        }

        Object[][] fees = {
                {"SERVICE", "Phí dịch vụ", true, "PER_M2", true, "10000"},
                {"MANAGEMENT", "Phí quản lý", true, "PER_M2", true, "7000"},
                {"SANITATION", "Phí vệ sinh", true, "PER_RESIDENT", false, "6000"},
                {"MOTORCYCLE_PARKING", "Phí gửi xe máy", true, "PER_MOTORCYCLE", false, "70000"},
                {"CAR_PARKING", "Phí gửi ô tô", true, "PER_CAR", false, "1200000"}
        };
        try (Connection connection = database.openConnection();
             PreparedStatement insertFee = connection.prepareStatement(
                     "INSERT INTO fee_types(code, name, required, calculation_basis, active) VALUES (?, ?, ?, ?, ?)");
             PreparedStatement insertRate = connection.prepareStatement("""
                     INSERT INTO fee_rates(fee_type_id, unit_price, effective_from, created_by)
                     SELECT id, ?, '2026-01-01', ? FROM fee_types WHERE code = ?
                     """)) {
            for (Object[] fee : fees) {
                for (int index = 0; index < 5; index++) insertFee.setObject(index + 1, fee[index]);
                insertFee.executeUpdate();
                insertRate.setBigDecimal(1, new BigDecimal((String) fee[5]));
                insertRate.setLong(2, adminId);
                insertRate.setString(3, (String) fee[0]);
                assertEquals(1, insertRate.executeUpdate());
            }
        }
    }

    private static void verifyResidentManagement(Database database, AppRepository repository, AppUser admin) throws Exception {
        ApartmentService apartments = new ApartmentService(repository);
        apartments.save(admin, new Apartment(null, "T0901", "HK-T0901", new BigDecimal("60.00"),
                "Test household", "0900000901", LocalDate.now().minusDays(1), OccupancyStatus.OCCUPIED, true));
        apartments.save(admin, new Apartment(null, "T0902", "HK-T0902", new BigDecimal("60.00"),
                "Inactive household", "0900000902", LocalDate.now().minusDays(1), OccupancyStatus.VACANT, false));
        var apartment = repository.listApartments().stream().filter(value -> value.code().equals("T0901")).findFirst().orElseThrow();
        var inactiveApartment = repository.listApartments().stream().filter(value -> value.code().equals("T0902")).findFirst().orElseThrow();
        ResidentService residents = new ResidentService(repository);
        String firstId = "%012d".formatted(System.currentTimeMillis() % 1_000_000_000_000L);
        String secondId = "%012d".formatted((System.currentTimeMillis() + 1) % 1_000_000_000_000L);
        try {
            Resident head = new Resident(null, apartment.id(), "Đỗ Gia Ngọc", LocalDate.now().minusYears(30),
                    Gender.FEMALE, firstId, HouseholdRelationship.HEAD, LocalDate.now().minusYears(1));
            residents.save(admin, head, false);
            Resident child = new Resident(null, apartment.id(), "Đỗ Minh An", LocalDate.now().minusYears(10),
                    Gender.MALE, null, HouseholdRelationship.CHILD, LocalDate.now().minusYears(2));
            residents.save(admin, child, false);
            Resident nextHead = new Resident(null, apartment.id(), "Trần Thị Bảo", LocalDate.now().minusYears(28),
                    Gender.FEMALE, secondId, HouseholdRelationship.HEAD, LocalDate.now().minusYears(1));
            assertThrows(HouseholdHeadExistsException.class, () -> residents.save(admin, nextHead, false));
            assertThrows(IllegalArgumentException.class, () -> residents.save(admin,
                    new Resident(null, apartment.id(), "Resident born after move-in", LocalDate.now().minusYears(10),
                            Gender.FEMALE, null, HouseholdRelationship.OTHER, LocalDate.now().minusYears(11)), false));
            assertThrows(IllegalArgumentException.class, () -> residents.save(admin,
                    new Resident(null, inactiveApartment.id(), "Resident in inactive apartment", LocalDate.now().minusYears(10),
                            Gender.MALE, null, HouseholdRelationship.HEAD, LocalDate.now().minusYears(1)), false));
            residents.save(admin, nextHead, true);
            assertTrue(residents.list(admin, apartment.id()).stream()
                    .anyMatch(value -> value.fullName().equals("Đỗ Gia Ngọc") && value.relationship() == HouseholdRelationship.OTHER));
            assertTrue(residents.search(admin, "ngoc").stream()
                    .anyMatch(entry -> entry.resident() != null && entry.resident().fullName().equals("Đỗ Gia Ngọc")));
            assertTrue(residents.search(admin, firstId).stream()
                    .anyMatch(entry -> entry.resident() != null && entry.resident().nationalId().equals(firstId)));
            assertThrows(IllegalArgumentException.class, () -> residents.save(admin,
                    new Resident(null, apartment.id(), "Người lớn", LocalDate.now().minusYears(30), Gender.MALE,
                            null, HouseholdRelationship.OTHER, LocalDate.now()), false));
        } finally {
            try (Connection connection = database.openConnection();
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM residents WHERE apartment_id = ?")) {
                delete.setLong(1, apartment.id());
                delete.executeUpdate();
                delete.setLong(1, inactiveApartment.id());
                delete.executeUpdate();
            }
            try (Connection connection = database.openConnection();
                 PreparedStatement update = connection.prepareStatement(
                         "DELETE FROM apartments WHERE id IN (?, ?)")) {
                update.setLong(1, apartment.id());
                update.setLong(2, inactiveApartment.id());
                update.executeUpdate();
            }
        }
    }

    private static void verifyResidentRequestManagement(Database database, AppRepository repository,
                                                        AppUser admin) throws Exception {
        var apartments = repository.listApartments();
        var apartment = apartments.getFirst();
        var outsideResident = new AppUser(101, "outside-check", "Cư dân khác", Role.RESIDENT, apartments.get(1).id());
        ResidentRequestService requests = new ResidentRequestService(repository);
        String subject = "Yêu cầu bảo trì " + System.currentTimeMillis();
        String username = "request-" + java.util.UUID.randomUUID();
        try {
            repository.createUser(username, "unused", "Nguyễn Minh An", Role.RESIDENT, apartment.id());
            var resident = repository.findLoginCredential(username).user();
            var submission = new ResidentRequestInput(null, apartment.id(), "Tên người khác",
                    RequestCategory.MAINTENANCE, subject, "Vòi bếp nhỏ nước liên tục.", RequestStatus.RECEIVED, null, 0);
            assertThrows(SecurityException.class, () -> requests.save(outsideResident, submission));
            requests.save(resident, submission);
            ResidentRequest created = requests.list(admin).stream()
                    .filter(request -> request.subject().equals(subject)).findFirst().orElseThrow();
            assertEquals(apartment.code(), created.apartmentCode());
            assertEquals(resident.displayName(), created.reporterName());
            assertEquals(resident.username(), created.createdByUsername());
            assertEquals(RequestStatus.RECEIVED, created.status());
            assertNotNull(created.createdAt());
            try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(
                         "SELECT created_by FROM resident_requests WHERE id = ?")) {
                query.setLong(1, created.id());
                try (ResultSet result = query.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals(resident.id(), result.getLong(1));
                }
            }
            assertThrows(IllegalArgumentException.class, () -> requests.save(admin,
                    new ResidentRequestInput(null, apartment.id(), "Nguyễn Minh An", RequestCategory.MAINTENANCE,
                            subject + " mới", "Yêu cầu mới không thể được đánh dấu đang xử lý.",
                            RequestStatus.IN_PROGRESS, null, 0)));
            var response = new ResidentRequestInput(created.id(), apartment.id(), created.reporterName(),
                    created.category(), created.subject(), created.description(), RequestStatus.IN_PROGRESS,
                    "Đã phân công kỹ thuật viên.", created.revision());
            assertThrows(SecurityException.class, () -> requests.save(resident, response));
            requests.save(admin, response);
            assertTrue(requests.list(outsideResident).stream().noneMatch(request -> request.id() == created.id()));
            ResidentRequest updated = requests.list(resident).stream()
                    .filter(request -> request.id() == created.id()).findFirst().orElseThrow();
            assertEquals(RequestStatus.IN_PROGRESS, updated.status());
            assertNull(updated.createdByUsername());
            assertEquals(resident.username(), requests.list(admin).stream().filter(r -> r.id() == created.id())
                    .findFirst().orElseThrow().createdByUsername());
            assertEquals("Đã phân công kỹ thuật viên.", updated.handlingNote());
            assertNotNull(updated.updatedAt());
        } finally {
            try (Connection connection = database.openConnection();
                 PreparedStatement delete = connection.prepareStatement(
                         "DELETE FROM resident_requests WHERE apartment_id = ? AND subject = ?");
                 PreparedStatement deleteUser = connection.prepareStatement("DELETE FROM app_users WHERE username = ?")) {
                delete.setLong(1, apartment.id());
                delete.setString(2, subject);
                delete.executeUpdate();
                deleteUser.setString(1, username);
                deleteUser.executeUpdate();
            }
        }
    }

    private static void verifyAccountManagement(Database database, AppRepository repository,
                                                AuthService auth, AppUser admin, String adminPassword) throws Exception {
        String username = "account-check-" + System.currentTimeMillis();
        String email = username + "@gmail.com";
        String phone = "090" + String.valueOf(System.currentTimeMillis()).substring(7) + "1";
        String residentUsername = username + "-resident";
        String residentEmail = residentUsername + "@gmail.com";
        String residentPhone = "091" + String.valueOf(System.currentTimeMillis()).substring(7) + "1";
        AccountService accounts = new AccountService(repository);
        try {
            assertThrows(IllegalArgumentException.class, () -> accounts.create(admin, username,
                    "Tài khoản kiểm tra", Role.ACCOUNTANT, "x".repeat(73), "x".repeat(73)));
            accounts.create(admin, username, "Tài khoản kiểm tra", Role.ACCOUNTANT,
                    null, email, phone, "BlueMoon123", "BlueMoon123");
            AppUser account = auth.login(email, "BlueMoon123");
            assertNotNull(account);
            assertNotNull(auth.login(phone, "BlueMoon123"));
            assertNotNull(auth.login(username.toUpperCase(java.util.Locale.ROOT), "BlueMoon123"));
            accounts.changePassword(account, "BlueMoon123", "NewMoon123", "NewMoon123");
            assertNotNull(auth.login(email, "NewMoon123"));
            assertThrows(IllegalArgumentException.class, () -> accounts.resetPassword(admin, account.id(),
                    "wrong-password", "Recovered123", "Recovered123"));
            assertNotNull(auth.login(email, "NewMoon123"));
            accounts.create(admin, residentUsername, "Người dùng kiểm tra", Role.RESIDENT,
                    repository.listApartments().getFirst().id(), residentEmail, residentPhone,
                    "Resident123", "Resident123");
            AppUser resident = auth.login(residentEmail, "Resident123");
            assertNotNull(resident);
            assertEquals(Role.RESIDENT, resident.role());
            assertEquals(repository.listApartments().getFirst().id(), resident.apartmentId());
            for (int attempt = 0; attempt < 4; attempt++) assertNull(auth.login(username, "wrong-password"));
            assertThrows(AccountLockedException.class, () -> auth.login(username, "wrong-password"));
            assertThrows(AccountLockedException.class, () -> auth.login(username, "NewMoon123"));
            accounts.resetPassword(admin, account.id(), adminPassword, "Recovered123", "Recovered123");
            assertNull(auth.login(email, "NewMoon123"));
            assertEquals(account.id(), auth.login(phone, "Recovered123").id());
        } finally {
            try (Connection connection = database.openConnection();
                 PreparedStatement delete = connection.prepareStatement("DELETE FROM app_users WHERE username IN (?, ?)")) {
                delete.setString(1, username);
                delete.setString(2, residentUsername);
                delete.executeUpdate();
            }
        }
    }

    private static long feeId(Database database, String code) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement query = connection.prepareStatement("SELECT id FROM fee_types WHERE code = ?")) {
            query.setString(1, code);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) throw new SQLException("Không tìm thấy khoản thu: " + code);
                return result.getLong(1);
            }
        }
    }

    private static void setFeeActive(Database database, String code, boolean active) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement update = connection.prepareStatement("UPDATE fee_types SET active = ? WHERE code = ?")) {
            update.setBoolean(1, active);
            update.setString(2, code);
            update.executeUpdate();
        }
    }

    private static void removeFee(Database database, String code) throws SQLException {
        try (Connection connection = database.openConnection()) {
            try (PreparedStatement deleteContributions = connection.prepareStatement(
                    "DELETE c FROM contributions c JOIN fee_types f ON f.id = c.fee_type_id WHERE f.code = ?")) {
                deleteContributions.setString(1, code);
                deleteContributions.executeUpdate();
            }
            try (PreparedStatement deleteCampaign = connection.prepareStatement(
                    "DELETE c FROM contribution_campaigns c JOIN fee_types f ON f.id = c.fee_type_id WHERE f.code = ?")) {
                deleteCampaign.setString(1, code);
                deleteCampaign.executeUpdate();
            }
            try (PreparedStatement deleteFee = connection.prepareStatement(
                    "DELETE FROM fee_types WHERE code = ? AND id NOT IN (SELECT fee_type_id FROM charges)")) {
                deleteFee.setString(1, code);
                deleteFee.executeUpdate();
            }
        }
    }

    private static void addRate(Database database, long feeId, BigDecimal unitPrice,
                                LocalDate effectiveFrom, long userId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement insert = connection.prepareStatement(
                     "INSERT INTO fee_rates(fee_type_id, unit_price, effective_from, created_by) VALUES (?, ?, ?, ?)")) {
            insert.setLong(1, feeId);
            insert.setBigDecimal(2, unitPrice);
            insert.setDate(3, java.sql.Date.valueOf(effectiveFrom));
            insert.setLong(4, userId);
            insert.executeUpdate();
        }
    }

    private static void removeRate(Database database, long feeId, LocalDate effectiveFrom) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement delete = connection.prepareStatement(
                     "DELETE FROM fee_rates WHERE fee_type_id = ? AND effective_from = ?")) {
            delete.setLong(1, feeId);
            delete.setDate(2, java.sql.Date.valueOf(effectiveFrom));
            delete.executeUpdate();
        }
    }

    private static long userId(Database database, String username) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement query = connection.prepareStatement("SELECT id FROM app_users WHERE username = ?")) {
            query.setString(1, username);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) throw new SQLException("Không tìm thấy tài khoản khởi tạo: " + username);
                return result.getLong(1);
            }
        }
    }

    private static int residentCount(AppRepository repository) throws SQLException {
        int count = 0;
        for (Apartment apartment : repository.listApartments()) {
            count += repository.listResidents(apartment.id()).size();
        }
        return count;
    }

    private static void simulateLegacyPayment(Database database, long chargeId, LocalDate paidOn,
                                              BigDecimal amount, long userId) throws Exception {
        try (Connection connection = database.openConnection()) {
            try (Statement alter = connection.createStatement()) {
                alter.executeUpdate("ALTER TABLE charges DROP COLUMN vehicle_days_snapshot");
                alter.executeUpdate("ALTER TABLE payments DROP CHECK chk_payment_applied,"
                        + " DROP COLUMN payer_name, DROP COLUMN applied_amount");
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO payments(charge_id, paid_at, amount, method, reference, note, recorded_by)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                insert.setLong(1, chargeId);
                insert.setObject(2, paidOn.atStartOfDay());
                insert.setBigDecimal(3, amount);
                insert.setString(4, PaymentMethod.CASH.name());
                insert.setString(5, null);
                insert.setString(6, "Legacy payment");
                insert.setLong(7, userId);
                insert.executeUpdate();
            }
        }
        new DatabaseBootstrap(database).initialize();
    }

    private static void removePeriod(Database database, int year, int month) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long id = -1;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT id FROM billing_periods WHERE period_year = ? AND period_month = ?")) {
                    query.setInt(1, year);
                    query.setInt(2, month);
                    try (ResultSet result = query.executeQuery()) {
                        if (result.next()) id = result.getLong(1);
                    }
                }
                if (id >= 0) {
                    try (PreparedStatement deleteApplications = connection.prepareStatement(
                            "DELETE FROM credit_applications WHERE charge_id IN (SELECT id FROM charges WHERE billing_period_id = ?)"
                                    + " OR credit_id IN (SELECT id FROM apartment_credits WHERE source_payment_id IN"
                                    + " (SELECT id FROM payments WHERE charge_id IN (SELECT id FROM charges WHERE billing_period_id = ?)))")) {
                        deleteApplications.setLong(1, id);
                        deleteApplications.setLong(2, id);
                        deleteApplications.executeUpdate();
                    }
                    try (PreparedStatement deleteCredits = connection.prepareStatement(
                            "DELETE FROM apartment_credits WHERE source_payment_id IN"
                                    + " (SELECT id FROM payments WHERE charge_id IN (SELECT id FROM charges WHERE billing_period_id = ?))")) {
                        deleteCredits.setLong(1, id);
                        deleteCredits.executeUpdate();
                    }
                    try (PreparedStatement deletePayments = connection.prepareStatement(
                            "DELETE FROM payments WHERE charge_id IN (SELECT id FROM charges WHERE billing_period_id = ?)")) {
                        deletePayments.setLong(1, id);
                        deletePayments.executeUpdate();
                    }
                    try (PreparedStatement deleteCharges = connection.prepareStatement(
                            "DELETE FROM charges WHERE billing_period_id = ?")) {
                        deleteCharges.setLong(1, id);
                        deleteCharges.executeUpdate();
                    }
                    try (PreparedStatement deletePeriod = connection.prepareStatement("DELETE FROM billing_periods WHERE id = ?")) {
                        deletePeriod.setLong(1, id);
                        deletePeriod.executeUpdate();
                    }
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static void removeUtilityBill(Database database, int year, int month, long apartmentId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement delete = connection.prepareStatement(
                     "DELETE FROM utility_bills WHERE period_year = ? AND period_month = ? AND apartment_id = ? AND utility_type = 'ELECTRICITY'")) {
            delete.setInt(1, year);
            delete.setInt(2, month);
            delete.setLong(3, apartmentId);
            delete.executeUpdate();
        }
    }

    private static void removeVehicles(Database database, String motorcyclePlate, String carPlate) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement delete = connection.prepareStatement(
                     "DELETE FROM vehicles WHERE license_plate IN (?, ?)")) {
            delete.setString(1, motorcyclePlate);
            delete.setString(2, carPlate);
            delete.executeUpdate();
        }
    }

    private static boolean hasCheckConstraint(Database database, String table, String constraint) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT 1 FROM information_schema.table_constraints "
                             + "WHERE constraint_schema = DATABASE() AND table_name = ? "
                             + "AND constraint_name = ? AND constraint_type = 'CHECK'")) {
            query.setString(1, table);
            query.setString(2, constraint);
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }
}
