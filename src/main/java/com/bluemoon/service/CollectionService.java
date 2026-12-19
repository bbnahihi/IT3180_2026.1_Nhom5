package com.bluemoon.service;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.HouseholdDebt;
import com.bluemoon.model.Domain.PaymentApplication;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentReceipt;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.PaymentCorrection;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public final class CollectionService {
    private final AppRepository repository;

    public CollectionService(AppRepository repository) {
        this.repository = repository;
    }

    public List<ChargeSummary> charges(AppUser user, Long periodId, String search) throws SQLException {
        return charges(user, periodId, search, null, false, AppRepository.ChargeOrder.DEFAULT).rows();
    }

    public AppRepository.Page<ChargeSummary> chargePage(AppUser user, Long periodId, String search, int index, int size)
            throws SQLException {
        return charges(user, periodId, search, new AppRepository.PageRequest(index, size), false, AppRepository.ChargeOrder.DEFAULT);
    }

    public AppRepository.Page<ChargeSummary> charges(AppUser user, Long periodId, String search,
            AppRepository.PageRequest page, boolean outstandingOnly, AppRepository.ChargeOrder order) throws SQLException {
        if (outstandingOnly) AccessRules.requireAnyRole(user, Role.ACCOUNTANT, Role.RESIDENT);
        else AccessRules.requireSignedIn(user);
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return new AppRepository.Page<>(List.of(), 0);
        return repository.chargePage(periodId, search, apartmentId, page, outstandingOnly, order);
    }

    public AppRepository.Page<ChargeSummary> matchCandidates(AppUser user, String term, int index, int size) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        return repository.chargePage(null, term, null, new AppRepository.PageRequest(index, size));
    }

    public List<ChargeSummary> chargesForApartment(AppUser user, long periodId, long apartmentId) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() == Role.RESIDENT && !Long.valueOf(apartmentId).equals(user.apartmentId())) return List.of();
        return repository.listCharges(periodId, "", apartmentId);
    }

    public List<HouseholdDebt> debts(AppUser user, long periodId, Integer floorFrom, Integer floorTo,
                                     ChargeStatus status) throws SQLException {
        return debts(user, periodId, floorFrom, floorTo, status, "");
    }

    public List<HouseholdDebt> debts(AppUser user, Long periodId, Integer floorFrom, Integer floorTo,
                                     ChargeStatus status, String apartmentSearch) throws SQLException {
        return debts(user, new DebtFilter(periodId, floorFrom, floorTo, status, apartmentSearch, DebtAge.ALL, null),
                null, false).rows();
    }

    public enum DebtAge { ALL, OUTSTANDING, OVERDUE, AGED, FOLLOW_UP }
    public record DebtFilter(Long periodId, Integer floorFrom, Integer floorTo, ChargeStatus status,
                             String apartmentSearch, DebtAge age, LocalDate asOf) {}
    public record DebtSummary(long total, BigDecimal totalDue, BigDecimal paid, long complete, long billed,
                              long outstanding) {
        public static final DebtSummary EMPTY = new DebtSummary(0, BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0);
        public BigDecimal balance() { return totalDue.subtract(paid); }
    }
    public record DebtPage(List<HouseholdDebt> rows, DebtSummary summary) {}

    public DebtPage debtPage(AppUser user, DebtFilter filter, int index, int size) throws SQLException {
        return debts(user, filter, new AppRepository.PageRequest(index, size), false);
    }

    public List<HouseholdDebt> exportDebts(AppUser user, DebtFilter filter) throws SQLException {
        return debts(user, filter, null, true).rows();
    }

    private DebtPage debts(AppUser user, DebtFilter filter, AppRepository.PageRequest page, boolean export)
            throws SQLException {
        AccessRules.requireSignedIn(user);
        if (filter.periodId() != null && filter.periodId() <= 0) throw new IllegalArgumentException("Chọn kỳ thu cần xem.");
        Integer floorFrom = filter.floorFrom(), floorTo = filter.floorTo();
        if ((floorFrom != null && (floorFrom < 1 || floorFrom > 30))
                || (floorTo != null && (floorTo < 1 || floorTo > 30))
                || (floorFrom != null && floorTo != null && floorFrom > floorTo)) {
            throw new IllegalArgumentException("Khoảng tầng phải nằm trong tầng 1 đến 30 và có thứ tự hợp lệ.");
        }
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return new DebtPage(List.of(), DebtSummary.EMPTY);
        return repository.householdDebts(apartmentId, filter, page, export);
    }

    public PaymentReceipt recordPayment(AppUser user, long chargeId, BigDecimal amount, String payerName,
                                        LocalDate paidOn, PaymentMethod method, String reference, String note)
            throws SQLException {
        return recordPayment(user, chargeId, amount, payerName, paidOn, method, reference, note, null);
    }

    public PaymentReceipt recordPayment(AppUser user, long chargeId, BigDecimal amount, String payerName,
                                        LocalDate paidOn, PaymentMethod method, String reference, String note,
                                        BigDecimal expectedBalance) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        String payer = payerName == null ? "" : payerName.strip().replaceAll("\\s+", " ");
        if (payer.isEmpty() || payer.length() > 50) {
            throw new IllegalArgumentException("Tên người nộp phải có từ 1 đến 50 ký tự.");
        }
        if (paidOn == null || paidOn.isAfter(LocalDate.now(VIETNAM))) {
            throw new IllegalArgumentException("Ngày thu không được ở tương lai.");
        }
        if (method == null) throw new IllegalArgumentException("Cần chọn hình thức thanh toán.");
        String paymentReference = reference == null ? "" : reference.strip();
        if (paymentReference.isEmpty() || paymentReference.length() > 120) {
            throw new IllegalArgumentException("Mã giao dịch phải có từ 1 đến 120 ký tự.");
        }
        if (note != null && note.length() > 500) {
            throw new IllegalArgumentException("Ghi chú không được quá 500 ký tự.");
        }
        return repository.recordPayment(chargeId, amount, payer, paidOn, method, paymentReference, note,
                user.id(), expectedBalance);
    }

    public PaymentCorrection correctPayment(AppUser user, long paymentId, PaymentCorrection.Request request)
            throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        if (paymentId <= 0 || request == null || request.kind() == null) {
            throw new IllegalArgumentException("Cần chọn phiếu thu và loại xử lý.");
        }
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty() || reason.length() > 500) {
            throw new IllegalArgumentException("Lý do phải có từ 1 đến 500 ký tự.");
        }
        String key = request.idempotencyKey() == null ? "" : request.idempotencyKey().strip();
        if (key.isEmpty() || key.length() > 120) throw new IllegalArgumentException("Mã yêu cầu không hợp lệ.");
        LocalDate today = LocalDate.now(VIETNAM);
        switch (request.kind()) {
            case REFUND -> {
                BillingRules.validatePaymentAmount(request.amount());
                if (request.refundDate() == null || request.refundDate().isAfter(today)) {
                    throw new IllegalArgumentException("Ngày hoàn tiền phải được chọn và không được ở tương lai.");
                }
            }
            case VOID -> {
                if (request.amount() != null || request.refundDate() != null) {
                    throw new IllegalArgumentException("Hủy phiếu thu không nhận số tiền hoặc ngày hoàn.");
                }
            }
            case ADJUSTMENT -> {
                BillingRules.validatePaymentAmount(request.amount() == null ? null : request.amount().abs());
                if (request.refundDate() != null) throw new IllegalArgumentException("Điều chỉnh không nhận ngày hoàn.");
            }
        }
        return repository.correctPayment(paymentId, new PaymentCorrection.Request(request.kind(), request.amount(),
                request.refundDate(), reason, key), user.id(), today);
    }

    public List<PaymentCorrection> paymentCorrections(AppUser user, long paymentId) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (paymentId <= 0) return List.of();
        return repository.listPaymentCorrections(paymentId, user.id());
    }

    public List<AnnualFeeEntry> annualStatement(AppUser user, int year) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        if (year < 1000 || year > LocalDate.now(VIETNAM).getYear()) {
            throw new IllegalArgumentException("Chọn năm sao kê hợp lệ.");
        }
        LocalDate start = LocalDate.of(year, 1, 1);
        return repository.listAnnualFeeEntries(user.id(), start, start.plusYears(1));
    }

    public List<PaymentRecord> payments(AppUser user, String search) throws SQLException {
        return payments(user, search, null);
    }

    public List<PaymentRecord> dashboardPayments(AppUser user, LocalDate today) throws SQLException {
        return payments(user, "", Objects.requireNonNull(today));
    }

    private List<PaymentRecord> payments(AppUser user, String search, LocalDate dashboardDate) throws SQLException {
        AccessRules.requireSignedIn(user);
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return List.of();
        if (dashboardDate == null) return repository.listPayments(search, apartmentId);
        return switch (user.role()) {
            case ACCOUNTANT -> repository.listPayments("", null, dashboardDate, 0);
            case ADMIN -> repository.listPayments("", null, null, 4);
            case RESIDENT -> repository.listPayments("", apartmentId, null, 2);
        };
    }

    public List<PaymentApplication> paymentsForCharge(AppUser user, long chargeId) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        if (chargeId <= 0) throw new IllegalArgumentException("Chọn khoản thu cần xem giao dịch.");
        if (user.apartmentId() == null) return List.of();
        return repository.listPaymentApplications(chargeId, user.apartmentId());
    }
}
