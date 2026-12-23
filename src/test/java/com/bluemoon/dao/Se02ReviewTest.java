package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.model.BankTransaction.Input;
import com.bluemoon.model.Domain.*;
import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.service.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** SE_02 review: each test states the expected business rule, so it fails on 70d2689 when the bug exists. */
class Se02ReviewTest {
    static final String HOST = System.getenv().getOrDefault("SE02_DB", "jdbc:mysql://127.0.0.1:3308/");
    static final String ROOT = "bluemoon_root_dev";
    static final AppUser ACC = new AppUser(1, "acc", "Ke Toan", Role.ACCOUNTANT);
    static final AppUser ADMIN = new AppUser(2, "adm", "Quan Tri", Role.ADMIN);
    static final LocalDate TODAY = LocalDate.now(VIETNAM);
    static final LocalDate FIRST = TODAY.withDayOfMonth(1);

    String schema;
    AppRepository repo;
    BankReconciliationService bank;
    CollectionService money;
    BillingService billing;

    @BeforeEach
    void freshSchema() throws Exception {
        schema = "se02_" + UUID.randomUUID().toString().substring(0, 8);
        root("CREATE DATABASE " + schema);
        var db = new Database(HOST + schema, "root", ROOT);
        new DatabaseBootstrap(db).initialize();
        repo = new AppRepository(db);
        bank = new BankReconciliationService(new BankTransactionRepository(db));
        money = new CollectionService(repo);
        billing = new BillingService(repo);
        sql("INSERT INTO app_users(id,username,password_hash,display_name,role) VALUES (1,'acc','x','Ke Toan','ACCOUNTANT'),(2,'adm','x','Quan Tri','ADMIN')");
        sql("INSERT INTO apartments(id,code,household_code,area_m2,household_name,contact_phone,move_in_date) VALUES (1,'A101','HK-1',50,'Ho Mot','0900000001','2020-01-01'),(2,'A102','HK-2',50,'Ho Hai','0900000002','2020-01-01')");
        sql("INSERT INTO fee_types(id,code,name,required,calculation_basis) VALUES (1,'SERVICE','Phi dich vu',TRUE,'PER_M2')");
        sql("INSERT INTO fee_rates(fee_type_id,unit_price,effective_from,created_by) VALUES (1,10000,'2020-01-01',1)");
    }

    @AfterEach
    void drop() throws Exception { root("DROP DATABASE " + schema); }

    static void root(String statement) throws Exception {
        try (var c = DriverManager.getConnection(HOST, "root", ROOT); var s = c.createStatement()) { s.execute(statement); }
    }

    void sql(String statement) throws Exception { root("USE " + schema); try (var c = DriverManager.getConnection(HOST + schema, "root", ROOT); var s = c.createStatement()) { s.execute(statement); } }

    BillingPeriod issue(LocalDate first) throws Exception {
        return billing.issue(ACC, first.getYear(), first.getMonthValue(), first, first.plusDays(27));
    }

    ChargeSummary charge(BillingPeriod period, String apartment) throws Exception {
        return repo.listCharges(period.id(), apartment).getFirst();
    }

    void voidPayment(long id) throws Exception {
        money.correctPayment(ACC, id, new PaymentCorrection.Request(PaymentCorrection.Kind.VOID, null, null, "Ghi nham can", UUID.randomUUID().toString()));
    }

    // F1a: the accountant posts a transfer to the wrong home, voids it, then posts it to the right home.
    @Test
    void voidedTransferCanBeRecordedAgainOnTheRightHome() throws Exception {
        var period = issue(FIRST);
        var amount = new BigDecimal(500000);
        money.recordPayment(ACC, charge(period, "A101").id(), amount, "Ho Hai", TODAY, PaymentMethod.BANK_TRANSFER, "FT-001", null);
        voidPayment(repo.listPayments("FT-001").getFirst().id());
        assertDoesNotThrow(() -> money.recordPayment(ACC, charge(period, "A102").id(), amount, "Ho Hai", TODAY,
                PaymentMethod.BANK_TRANSFER, "FT-001", null));
        assertEquals(0, charge(period, "A102").balance().signum());
    }

    // F1b: same mistake, but the real bank line arrives by CSV afterwards.
    @Test
    void statementLineOfVoidedReceiptCanBeMatched() throws Exception {
        var period = issue(FIRST);
        var amount = new BigDecimal(500000);
        money.recordPayment(ACC, charge(period, "A101").id(), amount, "Ho Hai", TODAY, PaymentMethod.BANK_TRANSFER, "FT-001", null);
        voidPayment(repo.listPayments("FT-001").getFirst().id());
        bank.importRows(ACC, List.of(new Input("FT-001", TODAY, amount, "Ho Hai", "nop phi")));
        var row = bank.list(ACC).getFirst();
        var right = charge(period, "A102");
        assertDoesNotThrow(() -> bank.match(ACC, row.id(), right.id(), right.balance()));
        assertEquals(0, charge(period, "A102").balance().signum());
    }

    // F1c: an imported line auto-posted by a wrong BM code, then the receipt is voided.
    @Test
    void voidingReceiptPostedFromStatementReturnsLineToPending() throws Exception {
        var period = issue(FIRST);
        var wrong = charge(period, "A101");
        bank.importRows(ACC, List.of(new Input("FT-009", TODAY, new BigDecimal(500000), "Ho Hai", "BM" + wrong.id())));
        voidPayment(repo.listPayments("FT-009").getFirst().id());
        assertTrue(bank.list(ACC).getFirst().pending(), "Dong sao ke phai tro ve trang thai cho");
    }

    // F2: one line for a closed month must not discard the other lines.
    @Test
    void closedPeriodChargeDoesNotRejectWholeStatement() throws Exception {
        var old = issue(FIRST.minusMonths(1));
        var now = issue(FIRST);
        billing.changeLock(ACC, old, true, false, "Chot so");
        var amount = new BigDecimal(500000);
        var rows = List.of(new Input("FT-A", TODAY, amount, "Ho Mot", "BM" + charge(now, "A101").id()),
                new Input("FT-B", TODAY, amount, "Ho Hai", "BM" + charge(old, "A102").id()));
        assertDoesNotThrow(() -> bank.importRows(ACC, rows));
        assertEquals(2, bank.list(ACC).size());
        assertEquals(0, charge(now, "A101").balance().signum());
        assertEquals(1, bank.list(ACC).stream().filter(b -> b.pending()).count());
    }

    // F3: NGHIEP_VU: utility bills are issued "kể cả khi các khoản phí định kỳ khác bị tắt".
    @Test
    void utilityBillIsIssuedWhenPeriodicFeesAreOff() throws Exception {
        new UtilityService(repo).save(ACC, new UtilityBillInput(null, FIRST.getYear(), FIRST.getMonthValue(), 1,
                UtilityType.ELECTRICITY, new BigDecimal(300000), "EVN", null));
        new FeeService(repo).setActive(ACC, 1, false);
        var period = assertDoesNotThrow(() -> issue(FIRST));
        assertEquals(1, repo.listCharges(period.id(), "").size());
    }

    // F4: money cannot be received for a charge years before that charge existed.
    @Test
    void paymentDateBeforeIssueDateIsRejected() throws Exception {
        var period = issue(FIRST);
        var target = charge(period, "A101").id();
        assertThrows(IllegalArgumentException.class, () -> money.recordPayment(ACC, target, new BigDecimal(500000), "Ho Mot",
                LocalDate.of(1990, 1, 1), PaymentMethod.CASH, "TM-1", null));
    }

    // F5: the admin overview lists a voided receipt as collected money.
    @Test
    void adminDashboardHidesVoidedReceipt() throws Exception {
        var period = issue(FIRST);
        money.recordPayment(ACC, charge(period, "A101").id(), new BigDecimal(500000), "Ho Mot", TODAY, PaymentMethod.CASH, "TM-1", null);
        voidPayment(repo.listPayments("TM-1").getFirst().id());
        assertEquals(0, money.dashboardPayments(ACC, TODAY).size());
        assertEquals(0, money.dashboardPayments(ADMIN, TODAY).size());
    }

    // F6: one person cannot be temporarily resident and temporarily absent on the same days.
    @Test
    void overlappingResidenceStatusIsRejected() throws Exception {
        sql("INSERT INTO residents(id,apartment_id,full_name,date_of_birth,gender,national_id,relationship,move_in_date) VALUES (1,1,'Ho Mot','1990-01-01','MALE','012345678901','HEAD','2020-01-01')");
        var service = new ResidenceChangeService(repo);
        service.record(ADMIN, 1, ResidenceStatus.values()[1], FIRST, FIRST.plusDays(20), "Lan mot");
        assertThrows(IllegalArgumentException.class, () -> service.record(ADMIN, 1, ResidenceStatus.values()[2],
                FIRST.plusDays(5), FIRST.plusDays(10), "Lan hai"));
    }
}
