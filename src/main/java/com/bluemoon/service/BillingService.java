package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.BillingPeriod;
import com.bluemoon.model.Domain.BillingPreview;
import com.bluemoon.model.Domain.Role;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public final class BillingService {
    private final AppRepository repository;

    public BillingService(AppRepository repository) {
        this.repository = repository;
    }

    public List<BillingPeriod> list(AppUser user) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() != Role.RESIDENT) return repository.listBillingPeriods();
        return user.apartmentId() == null ? List.of() : repository.listBillingPeriods(user.apartmentId());
    }

    public void changeLock(AppUser user, BillingPeriod period, boolean close, boolean year, String reason) throws SQLException {
        AccessRules.requireRole(user, close ? Role.ACCOUNTANT : Role.ADMIN);
        if (period == null || (year && !close)) throw new IllegalArgumentException("Chọn một kỳ thu hợp lệ.");
        if (reason == null || reason.isBlank() || reason.strip().length() > 255) {
            throw new IllegalArgumentException("Nhập lý do từ 1 đến 255 ký tự.");
        }
        repository.changePeriodLock(user.id(), period, close, year, reason.strip());
    }

    public List<String> history(AppUser user, long periodId) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ACCOUNTANT, Role.ADMIN);
        return repository.periodHistory(periodId);
    }

    public BillingPreview preview(AppUser user, int year, int month, LocalDate issueDate, LocalDate dueDate) throws SQLException {
        validatePeriod(user, year, month, issueDate, dueDate);
        return repository.previewPeriod(issueDate, dueDate);
    }

    public BillingPreview previewSupplement(AppUser user, long periodId) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        return repository.supplementPeriod(periodId, user.id(), null);
    }

    public BillingPreview supplement(AppUser user, long periodId, String token) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        if (token == null || token.isBlank()) throw new IllegalArgumentException("Hãy xem trước khoản thu bổ sung.");
        return repository.supplementPeriod(periodId, user.id(), token);
    }

    public void deleteUnpaid(AppUser user, long periodId, long expectedCharges) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        repository.deleteUnpaidPeriod(periodId, user.id(), expectedCharges);
    }

    private static void validatePeriod(AppUser user, int year, int month, LocalDate issueDate, LocalDate dueDate) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        if (year < 2000 || year > 2200 || month < 1 || month > 12) {
            throw new IllegalArgumentException("Tháng hoặc năm không hợp lệ.");
        }
        if (issueDate == null || dueDate == null || dueDate.isBefore(issueDate)) {
            throw new IllegalArgumentException("Hạn nộp phải cùng ngày hoặc sau ngày phát hành.");
        }
        if (issueDate.getYear() != year || issueDate.getMonthValue() != month) {
            throw new IllegalArgumentException("Ngày phát hành phải thuộc tháng của kỳ thu.");
        }
    }

    public BillingPeriod issue(AppUser user, int year, int month, LocalDate issueDate, LocalDate dueDate) throws SQLException {
        return issue(user, year, month, issueDate, dueDate, null);
    }

    public BillingPeriod issue(AppUser user, int year, int month, LocalDate issueDate, LocalDate dueDate,
                               String preview) throws SQLException {
        validatePeriod(user, year, month, issueDate, dueDate);
        try {
            return repository.issuePeriod(year, month, issueDate, dueDate, user.id(), preview);
        } catch (SQLException error) {
            if (error.getErrorCode() == 1062 && String.valueOf(error.getMessage()).contains("uq_billing_month")) {
                throw new IllegalArgumentException("Kỳ thu tháng " + month + "/" + year + " đã được phát hành.");
            }
            throw error;
        }
    }
}
