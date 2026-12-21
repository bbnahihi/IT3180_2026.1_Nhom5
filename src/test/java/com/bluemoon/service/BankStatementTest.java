package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BankStatementTest {
    private static final String HEADER = "reference,date,amount,payer,description\n";

    @Test
    void preservesQuotedCommasAndLineBreaks() throws Exception {
        var rows = BankReconciliationService.readStatement(new StringReader(HEADER
                + "AB12,2026-10-01,125000,Nguyễn An,\"BM123, phí điện\nĐã nhận\"\n"));
        var input = rows.getFirst();
        assertEquals(1, rows.size());
        assertEquals("AB12", input.reference());
        assertEquals(LocalDate.of(2026, 10, 1), input.date());
        assertEquals(new BigDecimal("125000"), input.amount());
        assertEquals("Nguyễn An", input.payer());
        assertEquals("BM123, phí điện\nĐã nhận", input.description());
    }

    @Test
    void checksRoleAndMonthBeforeReadingVariance() {
        var service = new BankReconciliationService(null);
        var accountant = new AppUser(1, "accountant", "Accountant", Role.ACCOUNTANT);
        var resident = new AppUser(2, "resident", "Resident", Role.RESIDENT);
        assertThrows(SecurityException.class, () -> service.variance(resident, YearMonth.now()));
        assertThrows(IllegalArgumentException.class, () -> service.variance(accountant, null));
        assertThrows(IllegalArgumentException.class, () -> service.variance(accountant, YearMonth.now().plusMonths(1)));
    }

    @Test
    void transferredContributionsRequireAReferenceBeforePosting() {
        var accountant = new AppUser(1, "accountant", "Accountant", Role.ACCOUNTANT);
        var service = new ContributionService(null);
        for (String reference : new String[]{null, " \t "}) {
            var contribution = new Contribution(1, 2, BigDecimal.ONE, LocalDate.now(),
                    PaymentMethod.BANK_TRANSFER, reference, null);
            assertThrows(IllegalArgumentException.class, () -> service.record(accountant, contribution));
        }
    }

    @Test
    void contributionsRejectAmountsBeyondTheLedgerLimit() {
        var accountant = new AppUser(1, "accountant", "Accountant", Role.ACCOUNTANT);
        var gift = new Contribution(1, 2, new BigDecimal("1000000000000000"), LocalDate.of(2025, 1, 1),
                PaymentMethod.CASH, null, null);
        assertThrows(IllegalArgumentException.class, () -> new ContributionService(null).record(accountant, gift));
    }

    @Test
    void rejectsIncorrectHeadersAndAmbiguousMoney() {
        assertThrows(IllegalArgumentException.class, () -> BankReconciliationService.readStatement(
                new StringReader("reference,date,total,payer,description\n")));
        assertThrows(IllegalArgumentException.class, () -> BankReconciliationService.readStatement(
                new StringReader(HEADER + "AB12,2026-10-01,125.000,QA,BM123\n")));
    }
}
