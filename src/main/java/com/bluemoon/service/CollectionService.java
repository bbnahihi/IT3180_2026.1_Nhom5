package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.ChargeSummary;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.HouseholdDebt;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.PaymentReceipt;
import com.bluemoon.model.Domain.PaymentRecord;
import com.bluemoon.model.Domain.Role;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public final class CollectionService {
    private final AppRepository repository;

    public CollectionService(AppRepository repository) {
        this.repository = repository;
    }

    public List<ChargeSummary> charges(AppUser user, Long periodId, String search) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() != Role.RESIDENT) return repository.listCharges(periodId, search);
        if (user.apartmentId() == null) return List.of();
        return repository.listCharges(periodId, search, user.apartmentId());
    }

    public List<ChargeSummary> chargesForApartment(AppUser user, long periodId, long apartmentId) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() == Role.RESIDENT && !Long.valueOf(apartmentId).equals(user.apartmentId())) return List.of();
        return repository.listCharges(periodId, "", apartmentId);
    }

    public List<HouseholdDebt> debts(AppUser user, long periodId, Integer floorFrom, Integer floorTo,
                                     ChargeStatus status) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (periodId <= 0) throw new IllegalArgumentException("Chọn kỳ thu cần xem.");
        if ((floorFrom != null && (floorFrom < 1 || floorFrom > 30))
                || (floorTo != null && (floorTo < 1 || floorTo > 30))
                || (floorFrom != null && floorTo != null && floorFrom > floorTo)) {
            throw new IllegalArgumentException("Khoảng tầng phải nằm trong tầng 1 đến 30 và có thứ tự hợp lệ.");
        }
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return List.of();
        return repository.listHouseholdDebts(periodId, apartmentId).stream()
                .filter(debt -> floorFrom == null || debt.floor() >= floorFrom)
                .filter(debt -> floorTo == null || debt.floor() <= floorTo)
                .filter(debt -> status == null || debt.status() == status)
                .toList();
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
        if (paidOn == null || paidOn.isAfter(LocalDate.now())) {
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

    public List<PaymentRecord> payments(AppUser user, String search) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() != Role.RESIDENT) return repository.listPayments(search);
        if (user.apartmentId() == null) return List.of();
        return repository.listPayments(search, user.apartmentId());
    }
}
