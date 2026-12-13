package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.dao.ExpenseRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ExpenseServiceTest {
    private final AppUser accountant = new AppUser(2, "accountant", "Kế toán", Role.ACCOUNTANT);
    private final ExpenseService service = new ExpenseService(
            new ExpenseRepository(new Database("jdbc:expense-test:no-driver", "", "")));
    private final LocalDate today = LocalDate.now();

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "RESIDENT"})
    void otherRolesCannotRecordOrReviewExpenses(Role role) {
        var user = new AppUser(1, "user", "User", role);
        assertThrows(SecurityException.class, () -> service.list(user));
        assertThrows(SecurityException.class, () -> service.history(user, 1));
        assertThrows(SecurityException.class, () -> service.record(user, today, "Điện", "Hành lang", BigDecimal.ONE));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "RESIDENT"})
    void onlyAccountantsCanCorrectAnExpense(Role role) {
        var user = new AppUser(1, "user", "User", role);
        var original = new com.bluemoon.model.Expense(1, today, "Điện", "Hành lang", BigDecimal.ONE, "QA", 0);
        assertThrows(SecurityException.class, () -> service.update(user, original, today,
                "Điện", "Chiếu sáng hành lang", BigDecimal.TEN));
        assertThrows(SQLException.class, () -> service.update(accountant, original, today,
                "Điện", "Chiếu sáng hành lang", BigDecimal.TEN));
    }

    @Test
    void signedOutUsersCannotRecordOrReviewExpenses() {
        assertThrows(SecurityException.class, () -> service.list(null));
        assertThrows(SecurityException.class, () -> service.history(null, 1));
        assertThrows(SecurityException.class, () -> service.record(null, today, "Điện", "Hành lang", BigDecimal.ONE));
    }

    @Test
    void accountantCanRequestTheLedger() {
        assertThrows(SQLException.class, () -> service.list(accountant));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "250000.00", "999999999999999"})
    void accountantCanSubmitPositiveWholeVndWithinStorageRange(String amount) {
        assertThrows(SQLException.class, () -> service.record(accountant, today, " Điện ", " Hành lang ", new BigDecimal(amount)));
    }

    @Test
    void rejectsMissingFutureAndUnsupportedDates() {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, null, "Điện", "Hành lang", BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today.plusDays(1), "Điện", "Hành lang", BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, LocalDate.of(999, 12, 31), "Điện", "Hành lang", BigDecimal.ONE));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void rejectsBlankCategory(String category) {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, category, "Hành lang", BigDecimal.ONE));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void rejectsBlankDescription(String description) {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, "Điện", description, BigDecimal.ONE));
    }

    @Test
    void rejectsTextOverStorageLimits() {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, "a".repeat(101), "Hành lang", BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, "Điện", "a".repeat(501), BigDecimal.ONE));
    }

    @Test
    void acceptsTrimmedTextAtStorageLimits() {
        assertThrows(SQLException.class, () -> service.record(accountant, today, " " + "a".repeat(100) + " ",
                " " + "a".repeat(500) + " ", BigDecimal.ONE));
    }

    @Test
    void rejectsMissingAmount() {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, "Điện", "Hành lang", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1000.25", "1000000000000000"})
    void rejectsAmountOutsideThePositiveWholeVndRange(String amount) {
        assertThrows(IllegalArgumentException.class, () -> service.record(accountant, today, "Điện", "Hành lang", new BigDecimal(amount)));
    }
}
