package com.bluemoon.service;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;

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
    void rejectsIncorrectHeadersAndAmbiguousMoney() {
        assertThrows(IllegalArgumentException.class, () -> BankReconciliationService.readStatement(
                new StringReader("reference,date,total,payer,description\n")));
        assertThrows(IllegalArgumentException.class, () -> BankReconciliationService.readStatement(
                new StringReader(HEADER + "AB12,2026-10-01,125.000,QA,BM123\n")));
    }
}
