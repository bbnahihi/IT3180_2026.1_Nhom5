package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UtilityBill;
import com.bluemoon.model.Domain.UtilityBillInput;
import com.bluemoon.model.Domain.UtilityType;
import com.bluemoon.model.Domain.VehicleType;
import com.bluemoon.service.BillingService;
import com.bluemoon.service.CollectionService;
import com.bluemoon.service.UtilityService;
import com.bluemoon.service.VehicleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlSprint2BillingTest {
    private static final String TEST_APARTMENT = "Q3001";
    // Each test owns its months so test order cannot collide on the one-period-per-month rule.
    private static final YearMonth APRIL = YearMonth.of(2099, 4);
    private static final YearMonth MAY = YearMonth.of(2099, 5);
    private static final YearMonth JULY = YearMonth.of(2099, 7);
    private static final YearMonth AUGUST = YearMonth.of(2099, 8);

    private final List<Long> apartments = new ArrayList<>();
    private final List<Long> periods = new ArrayList<>();
    private Database database;
    private AppRepository repository;
    private AppUser admin;
    private AppUser billingAccountant;
    private VehicleService vehicles;
    private UtilityService utilities;
    private CollectionService collections;

    @BeforeEach
    void connectToDemo() throws SQLException {
        String url = System.getenv("BLUEMOON_IT_DB_URL");
        assumeTrue("true".equals(System.getenv("BLUEMOON_IT_EXISTING_DB")) && url != null && !url.isBlank(),
                "Explicit opt-in required for the existing demo database.");
        database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        repository = new AppRepository(database);
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             var result = query.executeQuery("SELECT id FROM app_users WHERE username = 'admin' AND role = 'ADMIN' AND active")) {
            assertTrue(result.next(), "Seed the demo administrator before running Sprint 2 integration checks.");
            admin = new AppUser(result.getLong(1), "admin", "QA", Role.ADMIN);
        }
        billingAccountant = repository.findLoginCredential("le.thu.ngan").user();
        vehicles = new VehicleService(repository, java.time.Clock.fixed(
                java.time.Instant.parse("2099-06-01T00:00:00Z"), com.bluemoon.model.Domain.VIETNAM));
        utilities = new UtilityService(repository);
        collections = new CollectionService(repository);
    }

    @Test
    void sprint2DemoFeeTypesAndDecemberBillsPreserveNovemberLedger() throws SQLException {
        var fees = repository.listFeeTypes();
        for (String code : List.of("MOTORCYCLE_PARKING", "CAR_PARKING")) {
            var fee = fees.stream().filter(row -> row.code().equals(code)).findFirst().orElseThrow();
            assertTrue(fee.active() && fee.required(), code);
        }
        try (Connection connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT calculation_basis, active, required FROM fee_types WHERE code = ?
                """)) {
            for (UtilityType type : UtilityType.values()) {
                query.setString(1, "UTILITY_" + type.name());
                try (var fee = query.executeQuery()) {
                    assertTrue(fee.next(), type.name());
                    assertEquals("EXTERNAL_BILL", fee.getString("calculation_basis"));
                    assertTrue(fee.getBoolean("active"), type.name());
                    assertFalse(fee.getBoolean("required"), type.name());
                }
            }
        }
        var december = utilities.list(billingAccountant).stream().filter(bill -> bill.year() == 2026 && bill.month() == 12).toList();
        assertEquals(8, december.size());
        assertEquals(2_597_000, december.stream().mapToLong(bill -> bill.amount().longValueExact()).sum());

        var november = repository.listBillingPeriods().stream().filter(period -> period.year() == 2026 && period.month() == 11)
                .findFirst().orElseThrow();
        assertEquals(18, november.chargeCount());
        assertEquals(0, november.totalAmount().compareTo(BigDecimal.valueOf(10_905_500)));
        assertDebt(november, "A101", 816_000, 436_000, 380_000);

        var decemberPeriod = issue(YearMonth.of(2026, 12));
        assertEquals(44, decemberPeriod.chargeCount());
        assertEquals(0, decemberPeriod.totalAmount().compareTo(BigDecimal.valueOf(16_042_500)));
        assertDebt(decemberPeriod, "A101", 1_424_000, 0, 1_424_000);
    }

    @Test
    void canRegisterTheSamePlateAgainOnlyAfterDeactivation() throws SQLException {
        long firstApartment = addApartment(TEST_APARTMENT);
        long secondApartment = addApartment("Q3002");
        String plate = "98QA-28001";
        vehicles.register(admin, firstApartment, VehicleType.MOTORCYCLE, " 98qa 280.01 ");
        var original = vehicles.list(admin).stream().filter(vehicle -> vehicle.apartmentId() == firstApartment)
                .findFirst().orElseThrow();
        assertEquals(plate, original.licensePlate());
        assertTrue(original.active());
        assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, secondApartment, VehicleType.CAR, plate));
        assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, firstApartment, VehicleType.MOTORCYCLE, "invalid"));

        vehicles.deactivate(admin, original.id());
        vehicles.register(admin, secondApartment, VehicleType.CAR, plate);
        var registrations = vehicles.list(admin).stream().filter(vehicle -> plate.equals(vehicle.licensePlate()))
                .filter(vehicle -> apartments.contains(vehicle.apartmentId())).toList();
        assertEquals(2, registrations.size());
        assertTrue(registrations.stream().anyMatch(vehicle -> vehicle.id() == original.id() && !vehicle.active()));
        assertTrue(registrations.stream().anyMatch(vehicle -> vehicle.apartmentId() == secondApartment
                && vehicle.type() == VehicleType.CAR && vehicle.active()));
    }

    @Test
    void rejectsAnActiveDemoPlateEvenWhenFormattingDiffers() throws SQLException {
        long apartment = addApartment(TEST_APARTMENT);
        assertTrue(vehicles.list(admin).stream().anyMatch(vehicle -> vehicle.active()
                && vehicle.apartmentCode().equals("B809") && vehicle.licensePlate().equals("51H-22233")));
        assertThrows(IllegalArgumentException.class, () ->
                vehicles.register(admin, apartment, VehicleType.CAR, "51h 222.33"));
    }

    @Test
    void issuingWithoutCreditsDoesNotQueryAndInsertOncePerCharge() throws SQLException {
        // Global counters are meaningful only on the disposable, single-suite MySQL server.
        assumeTrue("true".equals(System.getenv("BLUEMOON_ISOLATED_UI")));
        for (int i = 0; i < 64; i++) addApartment("QA" + (4100 + i));
        try (var connection = database.openConnection(); var query = connection.createStatement()) {
            long before = billingStatements(query);
            var period = issue(YearMonth.of(2096, 5));
            long statements = billingStatements(query) - before;
            System.out.printf("Billing SQL: %d SELECT/INSERT for %d charges%n", statements, period.chargeCount());
            assertTrue(period.chargeCount() > 250);
            assertTrue(statements < 30, statements + " SELECT/INSERT statements for " + period.chargeCount() + " charges");
            assertEquals(period.chargeCount(), repository.listCharges(period.id(), "").size());
        }
    }

    private static long billingStatements(Statement query) throws SQLException {
        try (var rows = query.executeQuery("SHOW GLOBAL STATUS WHERE Variable_name IN ('Com_select', 'Com_insert')")) {
            long count = 0;
            while (rows.next()) count += rows.getLong(2);
            return count;
        }
    }

    @Test
    void issuesServiceAndManagementAtTheDocumentedDayRatioAndKeepsSnapshots() throws SQLException {
        long movedInId = addApartment(TEST_APARTMENT);
        String legacyCode = "Q3002";
        long legacyId = addApartment(legacyCode);
        YearMonth month = YearMonth.of(2096, 2);
        var handover = month.atDay(7);
        var movedIn = month.atDay(15);
        var initialPreview = repository.previewPeriod(month.atDay(1), month.atEndOfMonth());
        repository.saveApartment(new Apartment(movedInId, TEST_APARTMENT, "HK-" + TEST_APARTMENT,
                BigDecimal.valueOf(48), "QA Sprint 2", "0900000000", handover,
                com.bluemoon.model.Domain.OccupancyStatus.OCCUPIED, true, movedIn));
        var legacy = new Apartment(legacyId, legacyCode, "HK-" + legacyCode, BigDecimal.valueOf(48),
                "QA Sprint 2", "0900000000", handover, com.bluemoon.model.Domain.OccupancyStatus.OCCUPIED, true);
        repository.saveApartment(legacy);

        assertThrows(IllegalStateException.class, () -> repository.issuePeriod(month.getYear(), month.getMonthValue(),
                month.atDay(1), month.atEndOfMonth(), billingAccountant.id(), initialPreview.token()));
        var february = issue(month);
        var service = charge(february, TEST_APARTMENT, "Phí dịch vụ");
        assertCharge(service, CalculationBasis.PER_M2, 48, 10_000, 248_276, ChargeStatus.UNPAID);
        assertEquals(movedIn, service.prorationDate());
        var management = charge(february, TEST_APARTMENT, "Phí quản lý");
        assertCharge(management, CalculationBasis.PER_M2, 48, 7_000, 173_793, ChargeStatus.UNPAID);
        assertEquals(movedIn, management.prorationDate());
        var legacyService = charge(february, legacyCode, "Phí dịch vụ");
        assertCharge(legacyService, CalculationBasis.PER_M2, 48, 10_000, 480_000, ChargeStatus.UNPAID);
        assertNull(legacyService.prorationDate());

        repository.saveApartment(new Apartment(movedInId, TEST_APARTMENT, "HK-" + TEST_APARTMENT,
                BigDecimal.valueOf(48), "QA Sprint 2", "0900000000", handover,
                com.bluemoon.model.Domain.OccupancyStatus.OCCUPIED, true));
        assertEquals(service, charge(february, TEST_APARTMENT, "Phí dịch vụ"));
    }

    @Test
    void supplementForLeapDayArrivalBillsOnlyTheRegisteredDay() throws SQLException {
        var month = YearMonth.of(2092, 2);
        var period = issue(month);
        long home = addApartment(TEST_APARTMENT);
        repository.saveApartment(new Apartment(home, TEST_APARTMENT, "HK-" + TEST_APARTMENT,
                BigDecimal.valueOf(48), "QA Sprint 2", "0900000000", month.atDay(1),
                com.bluemoon.model.Domain.OccupancyStatus.OCCUPIED, true, month.atEndOfMonth()));
        vehicles.register(admin, home, VehicleType.MOTORCYCLE, "98QA-29101", month.atEndOfMonth());
        vehicles.register(admin, home, VehicleType.CAR, "98QA-29102", month.atEndOfMonth());
        var car = vehicles.list(admin).stream().filter(v -> v.apartmentId() == home && v.type() == VehicleType.CAR)
                .findFirst().orElseThrow();
        vehicles.deactivate(admin, car.id(), month.atEndOfMonth());
        var billing = new BillingService(repository);
        var preview = billing.previewSupplement(billingAccountant, period.id());
        var published = billing.supplement(billingAccountant, period.id(), preview.token());
        assertEquals(preview.totalAmount(), published.totalAmount());
        var bike = charge(period, TEST_APARTMENT, "Phí gửi xe máy");
        assertCharge(bike, CalculationBasis.PER_MOTORCYCLE, 1, 70_000, 2_414, ChargeStatus.UNPAID);
        assertEquals(29, bike.vehicleDays().monthDays());
        assertEquals(1, bike.vehicleDays().total());
        assertCharge(charge(period, TEST_APARTMENT, "Phí gửi ô tô"), CalculationBasis.PER_CAR,
                0, 1_200_000, 0, ChargeStatus.NO_CHARGE);
        assertDebt(period, TEST_APARTMENT, 16_552 + 11_586 + 2_414, 0, 30_552);
    }

    @Test
    void transferringOnApril30BillsOneDayToTheNewApartment() throws Exception {
        long first = addApartment(TEST_APARTMENT);
        long second = addApartment("Q3002");
        String plate = "98QA-29103";
        vehicles.register(admin, first, VehicleType.MOTORCYCLE, plate, APRIL.atDay(1));
        var bike = vehicles.list(admin).stream().filter(v -> v.apartmentId() == first).findFirst().orElseThrow();
        vehicles.deactivate(admin, bike.id(), APRIL.atEndOfMonth());
        vehicles.register(admin, second, VehicleType.MOTORCYCLE, plate, APRIL.atEndOfMonth());

        var period = issue(APRIL);
        var previous = charge(period, TEST_APARTMENT, "Phí gửi xe máy");
        var current = charge(period, "Q3002", "Phí gửi xe máy");
        assertEquals(29, previous.vehicleDays().total());
        assertEquals(67_667, previous.amount().intValueExact());
        assertEquals(1, current.vehicleDays().total());
        assertEquals(2_333, current.amount().intValueExact());
        assertDebt(period, "Q3002", 818_333, 0, 818_333);
        collections.recordPayment(billingAccountant, current.id(), BigDecimal.valueOf(2_333), "QA",
                java.time.LocalDate.now(com.bluemoon.model.Domain.VIETNAM),
                com.bluemoon.model.Domain.PaymentMethod.CASH, "QA-DEBT-" + current.id(), null);
        assertEquals(ChargeStatus.PAID, charge(period, "Q3002", "Phí gửi xe máy").status());
        assertDebt(period, "Q3002", 818_333, 2_333, 816_000);
    }

    @Test
    void parkingCountsRegisteredDaysAndPreservesIssuedSnapshots() throws SQLException {
        long apartment = addApartment(TEST_APARTMENT);
        vehicles.register(admin, apartment, VehicleType.MOTORCYCLE, "98QA-29001", APRIL.atDay(1));
        vehicles.register(admin, apartment, VehicleType.MOTORCYCLE, "98QA-29002", APRIL.atEndOfMonth());
        vehicles.register(admin, apartment, VehicleType.MOTORCYCLE, "98QA-29003", APRIL.minusMonths(1).atDay(1));
        vehicles.register(admin, apartment, VehicleType.CAR, "98QA-29004", APRIL.atDay(10));
        var registrations = vehicles.list(admin).stream().filter(vehicle -> vehicle.apartmentId() == apartment).toList();
        vehicles.deactivate(admin, registrations.stream().filter(vehicle -> vehicle.licensePlate().endsWith("29003"))
                .findFirst().orElseThrow().id(), APRIL.atDay(1));
        var carId = registrations.stream().filter(v -> v.type() == VehicleType.CAR).findFirst().orElseThrow().id();
        assertThrows(IllegalArgumentException.class, () -> vehicles.deactivate(admin, carId, APRIL.atDay(9)));
        vehicles.deactivate(admin, carId, APRIL.atDay(18));
        assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, apartment,
                VehicleType.CAR, "98QA-29004", APRIL.atDay(17)));
        vehicles.register(admin, apartment, VehicleType.CAR, "98QA-29004", APRIL.atDay(20));
        var newCar = vehicles.list(admin).stream().filter(v -> v.apartmentId() == apartment && v.active()
                && v.type() == VehicleType.CAR).findFirst().orElseThrow();
        vehicles.deactivate(admin, newCar.id(), MAY.atDay(1));
        vehicles.register(admin, apartment, VehicleType.CAR, "98QA-29005", MAY.plusMonths(1).atDay(1));
        assertThrows(IllegalArgumentException.class, () -> vehicles.register(admin, apartment,
                VehicleType.CAR, "98QA-29006", MAY.plusMonths(1).atDay(2)));

        var april = issue(APRIL);
        var motorcycle = charge(april, TEST_APARTMENT, "Phí gửi xe máy");
        var car = charge(april, TEST_APARTMENT, "Phí gửi ô tô");
        assertCharge(motorcycle, CalculationBasis.PER_MOTORCYCLE, 2, 70_000, 72_333, ChargeStatus.UNPAID);
        assertEquals(31, motorcycle.vehicleDays().total());
        assertCharge(car, CalculationBasis.PER_CAR, 1, 1_200_000, 760_000, ChargeStatus.UNPAID);
        assertEquals(19, car.vehicleDays().total());
        assertDebt(april, TEST_APARTMENT, 1_648_333, 0, 1_648_333);

        for (var vehicle : registrations) {
            if (vehicle.licensePlate().endsWith("29002")) {
                vehicles.deactivate(admin, vehicle.id(), MAY.atDay(1));
            }
        }
        var may = issue(MAY);
        assertCharge(charge(may, TEST_APARTMENT, "Phí gửi xe máy"), CalculationBasis.PER_MOTORCYCLE,
                1, 70_000, 70_000, ChargeStatus.UNPAID);
        assertCharge(charge(may, TEST_APARTMENT, "Phí gửi ô tô"), CalculationBasis.PER_CAR,
                0, 1_200_000, 0, ChargeStatus.NO_CHARGE);
        assertCharge(charge(april, TEST_APARTMENT, "Phí gửi xe máy"), CalculationBasis.PER_MOTORCYCLE,
                2, 70_000, 72_333, ChargeStatus.UNPAID);
        assertCharge(charge(april, TEST_APARTMENT, "Phí gửi ô tô"), CalculationBasis.PER_CAR,
                1, 1_200_000, 760_000, ChargeStatus.UNPAID);
    }

    @Test
    void enteringTheSameHouseholdServiceAndPeriodTwiceKeepsOneBill() throws SQLException {
        long apartment = addApartment(TEST_APARTMENT);
        var original = bill(null, AUGUST, apartment, UtilityType.ELECTRICITY, 350_000);
        utilities.save(billingAccountant, original);
        var firstSave = utilityBills(AUGUST, apartment).getFirst();

        utilities.save(billingAccountant, new UtilityBillInput(null, original.year(), original.month(), apartment, original.type(),
                new BigDecimal("900000"), "Other provider", "QA-OTHER"));
        var bills = utilityBills(AUGUST, apartment);
        assertEquals(1, bills.size());
        assertEquals(firstSave.id(), bills.getFirst().id());
        assertEquals(0, bills.getFirst().amount().compareTo(new BigDecimal("900000")));
        assertEquals("Other provider", bills.getFirst().provider());
    }

    @Test
    void publishesOnlyMatchingUtilityBillsAndLocksThemAfterPublication() throws SQLException {
        long apartment = addApartment(TEST_APARTMENT);
        utilities.save(billingAccountant, bill(null, JULY, apartment, UtilityType.ELECTRICITY, 350_000));
        utilities.save(billingAccountant, bill(null, JULY, apartment, UtilityType.WATER, 125_000));
        utilities.save(billingAccountant, bill(null, JULY, apartment, UtilityType.INTERNET, 200_000));
        utilities.save(billingAccountant, bill(null, AUGUST, apartment, UtilityType.ELECTRICITY, 800_000));
        var electricity = utilityBills(JULY, apartment).stream().filter(bill -> bill.type() == UtilityType.ELECTRICITY)
                .findFirst().orElseThrow();
        assertFalse(electricity.issued());
        utilities.save(billingAccountant, bill(electricity.id(), JULY, apartment, UtilityType.ELECTRICITY, 375_000));

        var july = issue(JULY);
        assertCharge(charge(july, TEST_APARTMENT, "Tiền điện"), CalculationBasis.EXTERNAL_BILL,
                1, 375_000, 375_000, ChargeStatus.UNPAID);
        assertCharge(charge(july, TEST_APARTMENT, "Tiền nước"), CalculationBasis.EXTERNAL_BILL,
                1, 125_000, 125_000, ChargeStatus.UNPAID);
        assertCharge(charge(july, TEST_APARTMENT, "Tiền internet"), CalculationBasis.EXTERNAL_BILL,
                1, 200_000, 200_000, ChargeStatus.UNPAID);
        assertEquals(3, collections.charges(admin, july.id(), TEST_APARTMENT).stream()
                .filter(charge -> charge.basis() == CalculationBasis.EXTERNAL_BILL).count());
        assertDebt(july, TEST_APARTMENT, 1_516_000, 0, 1_516_000);
        assertEquals(3, utilityBills(JULY, apartment).stream().filter(UtilityBill::issued).count());
        assertFalse(utilityBills(AUGUST, apartment).getFirst().issued());
        assertThrows(SQLException.class, () -> utilities.save(billingAccountant,
                bill(electricity.id(), JULY, apartment, UtilityType.ELECTRICITY, 900_000)));
        assertThrows(SQLException.class, () -> utilities.delete(billingAccountant, electricity.id()));
    }

    @Test
    void keepsIssuedIdentityAndScopesHistoryByApartmentAfterACodeIsReused() throws Exception {
        new com.bluemoon.config.DatabaseBootstrap(database).initialize();
        long original = addApartment(TEST_APARTMENT);
        utilities.save(billingAccountant, bill(null, MAY, original, UtilityType.WATER, 125_000));
        BillingPeriod period = issue(MAY);
        try (Connection connection = database.openConnection(); var rename = connection.prepareStatement("""
                UPDATE apartments SET code = 'Q3999', household_name = 'Hộ mới' WHERE id = ?
                """)) {
            rename.setLong(1, original);
            assertEquals(1, rename.executeUpdate());
        }
        long replacement = addApartment(TEST_APARTMENT, "HK-replacement");
        var resident = new AppUser(0, "qa-original", "QA", Role.RESIDENT, original);
        var otherResident = new AppUser(0, "qa-replacement", "QA", Role.RESIDENT, replacement);
        var charges = collections.charges(resident, period.id(), "Q3999");
        assertFalse(charges.isEmpty());
        assertTrue(charges.stream().anyMatch(charge -> charge.basis() == CalculationBasis.EXTERNAL_BILL));
        assertTrue(charges.stream().allMatch(charge -> TEST_APARTMENT.equals(charge.apartmentCode())
                && "QA Sprint 2".equals(charge.householdName())));
        assertTrue(collections.charges(otherResident, period.id(), "").isEmpty());
        var debts = collections.debts(resident, period.id(), 30, 30, null);
        assertEquals(1, debts.size());
        assertEquals(TEST_APARTMENT, debts.getFirst().apartmentCode());
        assertEquals("QA Sprint 2", debts.getFirst().householdName());
        assertTrue(collections.debts(otherResident, period.id(), null, null, null).isEmpty());
        var summary = repository.dashboard(resident);
        assertEquals(charges.stream().filter(charge -> charge.amount().signum() > 0).count(),
                summary.openCharges() + summary.paidCharges());

        var accountant = repository.findLoginCredential("le.thu.ngan").user();
        var payable = charges.stream().filter(charge -> charge.balance().signum() > 0).findFirst().orElseThrow();
        collections.recordPayment(accountant, payable.id(), BigDecimal.ONE, "QA", java.time.LocalDate.now(),
                com.bluemoon.model.Domain.PaymentMethod.CASH, "QA-R04-IDENTITY", null);
        var payment = collections.payments(resident, "QA-R04-IDENTITY").getFirst();
        assertEquals(TEST_APARTMENT, payment.apartmentCode());
        assertEquals("QA Sprint 2", payment.householdName());
        assertTrue(collections.payments(otherResident, "QA-R04-IDENTITY").isEmpty());
    }

    @Test
    void findsDebtByApartmentAndPeriodAndExcludesSettledRowsFromOverdueDebt() throws Exception {
        long apartment = addApartment(TEST_APARTMENT);
        var period = issue(YearMonth.of(2099, 9));
        var accountant = repository.findLoginCredential("le.thu.ngan").user();
        var cutoff = period.dueDate().plusMonths(3);
        var matches = collections.debts(accountant, null, null, null, null, " q3001 ");
        assertEquals(1, matches.size());
        var debt = matches.getFirst();
        assertEquals(period.label(), debt.period());
        assertFalse(debt.isOverdue(cutoff, 3));
        assertTrue(debt.isOverdue(cutoff.plusDays(1), 3));
        var otherResident = new AppUser(0, "qa-other", "QA", Role.RESIDENT, addApartment("Q3002"));
        assertTrue(collections.debts(otherResident, null, null, null, null, TEST_APARTMENT).isEmpty());
        var boundary = new CollectionService.DebtFilter(null, 30, 30, null, " q3001 ",
                CollectionService.DebtAge.AGED, cutoff);
        var aged = new CollectionService.DebtFilter(null, 30, 30, null, " q3001 ",
                CollectionService.DebtAge.AGED, cutoff.plusDays(1));
        assertEquals(0, collections.debtPage(accountant, boundary, 0, 1).summary().total());
        assertEquals(matches, collections.debtPage(accountant, aged, 0, 1).rows());
        assertEquals(matches, collections.exportDebts(accountant, aged));
        assertTrue(collections.exportDebts(otherResident, aged).isEmpty());

        for (var charge : collections.chargesForApartment(accountant, period.id(), apartment)) {
            if (charge.balance().signum() <= 0) continue;
            collections.recordPayment(accountant, charge.id(), charge.balance(), "QA", java.time.LocalDate.now(),
                    com.bluemoon.model.Domain.PaymentMethod.CASH, "QA-DEBT-" + charge.id(), null);
        }
        var paid = collections.debts(accountant, period.id(), null, null, ChargeStatus.PAID, TEST_APARTMENT).getFirst();
        assertEquals(0, paid.balance().signum());
        assertEquals(0, paid.totalDue().compareTo(paid.paid()));
        assertFalse(paid.isOverdue(cutoff.plusDays(1), 3));
        assertTrue(collections.debtPage(accountant, aged, 0, 1).rows().isEmpty());
        var settled = new CollectionService.DebtFilter(period.id(), null, null, ChargeStatus.PAID,
                TEST_APARTMENT, CollectionService.DebtAge.ALL, cutoff);
        var summary = collections.debtPage(accountant, settled, 0, 1).summary();
        assertEquals(1, summary.complete());
        assertEquals(1, summary.billed());
        assertEquals(0, summary.outstanding());
        assertEquals(0, paid.paid().compareTo(summary.paid()));
    }

    @Test
    void checksTheConfirmedBalanceBeforePostingAnOverpayment() throws Exception {
        addApartment(TEST_APARTMENT);
        var period = issue(YearMonth.of(2099, 6));
        var accountant = repository.findLoginCredential("le.thu.ngan").user();
        var payable = collections.charges(accountant, period.id(), TEST_APARTMENT).stream()
                .filter(charge -> charge.balance().signum() > 0).findFirst().orElseThrow();
        var paidOn = java.time.LocalDate.now();
        var cash = com.bluemoon.model.Domain.PaymentMethod.CASH;
        collections.recordPayment(accountant, payable.id(), BigDecimal.ONE, "QA", paidOn,
                cash, "QA-BALANCE-INITIAL", null);
        assertThrows(IllegalStateException.class, () -> collections.recordPayment(accountant, payable.id(),
                payable.balance(), "QA", paidOn, cash, "QA-BALANCE-CONFIRM", null, payable.balance()));
        assertTrue(collections.payments(accountant, "QA-BALANCE-CONFIRM").isEmpty());
        var currentBalance = payable.balance().subtract(BigDecimal.ONE);
        var receipt = collections.recordPayment(accountant, payable.id(), payable.balance(), "QA", paidOn,
                cash, "QA-BALANCE-CONFIRM", null, currentBalance);
        assertEquals(0, BigDecimal.ONE.compareTo(receipt.credit()));
    }

    @Test
    void skipsUtilityBillsWhenTheApartmentWasDeactivatedBeforeIssue() throws SQLException {
        long id = addApartment(TEST_APARTMENT);
        var month = YearMonth.of(2099, 6);
        utilities.save(billingAccountant, bill(null, month, id, UtilityType.WATER, 90000));
        var home = repository.listApartments().stream().filter(a -> a.id() == id).findFirst().orElseThrow();
        repository.saveApartment(new Apartment(id, home.code(), home.householdCode(), home.areaM2(),
                home.householdName(), home.contactPhone(), home.moveInDate(), home.occupancyStatus(), false));
        var period = issue(month);
        assertTrue(collections.charges(admin, period.id(), TEST_APARTMENT).isEmpty());
        assertEquals(1, utilityBills(month, id).size());
    }

    @Test
    void changingTheHeadPreservesTheApartmentContact() throws Exception {
        long apartmentId = addApartment(TEST_APARTMENT);
        var head = new com.bluemoon.model.Domain.Resident(null, apartmentId, "QA Chủ hộ",
                java.time.LocalDate.of(1980, 1, 1), com.bluemoon.model.Domain.Gender.MALE,
                null, com.bluemoon.model.Domain.HouseholdRelationship.HEAD, java.time.LocalDate.of(2020, 1, 1));
        repository.saveResident(head, false);
        assertEquals("QA Sprint 2", repository.listApartments().stream()
                .filter(apartment -> apartment.id().equals(apartmentId)).findFirst().orElseThrow().householdName());
    }

    private long addApartment(String code) throws SQLException {
        return addApartment(code, "HK-" + code);
    }

    private long addApartment(String code, String householdCode) throws SQLException {
        try (Connection connection = database.openConnection(); var insert = connection.prepareStatement("""
                INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, move_in_date)
                VALUES (?, ?, 48, 'QA Sprint 2', '0900000000', '2020-01-01')
                """, Statement.RETURN_GENERATED_KEYS)) {
            insert.setString(1, code);
            insert.setString(2, householdCode);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                assertTrue(keys.next());
                long id = keys.getLong(1);
                apartments.add(id);
                return id;
            }
        }
    }

    private BillingPeriod issue(YearMonth month) throws SQLException {
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             var credits = query.executeQuery("SELECT 1 FROM apartment_credits WHERE remaining_amount > 0 LIMIT 1")) {
            assertFalse(credits.next(), "Publication can consume existing credits. Run with a clean demo ledger.");
        }
        BillingPeriod period = new BillingService(repository).issue(billingAccountant, month.getYear(), month.getMonthValue(),
                month.atDay(1), month.atEndOfMonth());
        periods.add(period.id());
        return period;
    }

    private ChargeSummary charge(BillingPeriod period, String apartment, String fee) throws SQLException {
        return collections.charges(admin, period.id(), apartment).stream()
                .filter(charge -> charge.apartmentCode().equals(apartment) && charge.feeName().equals(fee))
                .findFirst().orElseThrow();
    }

    private void assertDebt(BillingPeriod period, String apartment, long totalDue, long paid, long balance) throws SQLException {
        var debt = collections.debts(admin, period.id(), null, null, null).stream()
                .filter(row -> row.apartmentCode().equals(apartment)).findFirst().orElseThrow();
        assertEquals(0, debt.totalDue().compareTo(BigDecimal.valueOf(totalDue)));
        assertEquals(0, debt.paid().compareTo(BigDecimal.valueOf(paid)));
        assertEquals(0, debt.balance().compareTo(BigDecimal.valueOf(balance)));
    }

    private static void assertCharge(ChargeSummary charge, CalculationBasis basis, long quantity, long unitPrice,
                                     long amount, ChargeStatus status) {
        assertEquals(basis, charge.basis());
        assertEquals(0, charge.quantity().compareTo(BigDecimal.valueOf(quantity)));
        assertEquals(0, charge.unitPrice().compareTo(BigDecimal.valueOf(unitPrice)));
        assertEquals(0, charge.amount().compareTo(BigDecimal.valueOf(amount)));
        assertEquals(0, charge.balance().compareTo(BigDecimal.valueOf(amount)));
        assertEquals(status, charge.status());
    }

    private static UtilityBillInput bill(Long id, YearMonth month, long apartment, UtilityType type, long amount) {
        return new UtilityBillInput(id, month.getYear(), month.getMonthValue(), apartment,
                type, BigDecimal.valueOf(amount), "QA provider", "QA-" + type);
    }

    private List<UtilityBill> utilityBills(YearMonth month, long apartment) throws SQLException {
        return utilities.list(billingAccountant).stream().filter(bill -> bill.apartmentId() == apartment
                && bill.year() == month.getYear() && bill.month() == month.getMonthValue()).toList();
    }

    @AfterEach
    void removeTemporaryRows() throws SQLException {
        if (apartments.isEmpty() && periods.isEmpty()) return;
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                for (long id : periods) {
                    delete(connection, "DELETE cr FROM apartment_credits cr JOIN payments pm ON pm.id = cr.source_payment_id "
                            + "JOIN charges c ON c.id = pm.charge_id WHERE c.billing_period_id = ? "
                            + "AND pm.reference = 'QA-BALANCE-CONFIRM'", id);
                    delete(connection, "DELETE pm FROM payments pm JOIN charges c ON c.id = pm.charge_id "
                            + "WHERE c.billing_period_id = ? "
                            + "AND (pm.reference IN ('QA-R04-IDENTITY', 'QA-BALANCE-INITIAL', 'QA-BALANCE-CONFIRM') "
                            + "OR pm.reference LIKE 'QA-DEBT-%')", id);
                    delete(connection, "DELETE FROM charges WHERE billing_period_id = ?", id);
                    delete(connection, "DELETE FROM billing_periods WHERE id = ?", id);
                }
                for (long id : apartments) {
                    delete(connection, "DELETE FROM utility_bills WHERE apartment_id = ?", id);
                    delete(connection, "DELETE FROM vehicles WHERE apartment_id = ?", id);
                    delete(connection, "DELETE FROM residents WHERE apartment_id = ?", id);
                    delete(connection, "DELETE FROM apartments WHERE id = ?", id);
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static void delete(Connection connection, String sql, long id) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }
}
