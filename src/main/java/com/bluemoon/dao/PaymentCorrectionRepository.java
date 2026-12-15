package com.bluemoon.dao;

import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.model.PaymentCorrection.Kind;
import com.bluemoon.model.PaymentCorrection.Request;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static java.math.BigDecimal.ZERO;

final class PaymentCorrectionRepository {
    private PaymentCorrectionRepository() {}

    private record Source(long chargeId, BigDecimal cash, BigDecimal allocated, LocalDate paidOn,
                          boolean refunded, boolean voided) {}

    private record Advance(BigDecimal total, BigDecimal remaining) {
        BigDecimal spent() { return total.subtract(remaining); }
    }

    static PaymentCorrection append(Connection connection, long paymentId, Request request, long userId,
                                    LocalDate today) throws SQLException {
        requireAccountant(connection, userId);
        PaymentCorrection recorded = findByKey(connection, request.idempotencyKey());
        if (recorded != null) {
            if (!sameRequest(recorded, paymentId, request, userId)) {
                throw new IllegalArgumentException("Mã yêu cầu đã được dùng cho một xử lý khác.");
            }
            return recorded;
        }

        Source source = loadSource(connection, paymentId);
        if (source.voided()) throw new IllegalArgumentException("Phiếu thu đã bị hủy.");
        var charge = AppRepository.lockChargeLedger(connection, source.chargeId());
        Advance advance = lockAdvance(connection, paymentId);
        BigDecimal cash = ZERO;
        BigDecimal allocation;
        LocalDate effectiveDate = today;
        switch (request.kind()) {
            case REFUND -> {
                effectiveDate = request.refundDate();
                if (effectiveDate.isBefore(source.paidOn())) {
                    throw new IllegalArgumentException("Ngày hoàn không được trước ngày thu.");
                }
                BigDecimal fromAllocation = request.amount().subtract(advance.remaining()).max(ZERO);
                if (fromAllocation.compareTo(source.allocated()) > 0) {
                    throw new IllegalArgumentException("Số tiền hoàn vượt quá tiền còn có thể hoàn; không được hoàn số dư đã sử dụng.");
                }
                cash = request.amount().negate();
                allocation = fromAllocation.negate();
            }
            case VOID -> {
                if (source.refunded() || advance.spent().signum() > 0) {
                    throw new IllegalArgumentException("Không thể hủy phiếu đã hoàn tiền hoặc đã sử dụng số dư nộp trước.");
                }
                effectiveDate = source.paidOn();
                cash = source.cash().negate();
                allocation = source.allocated().negate();
            }
            case ADJUSTMENT -> {
                allocation = request.amount();
                if (allocation.negate().compareTo(source.allocated()) > 0 || allocation.compareTo(advance.remaining()) > 0
                        || allocation.compareTo(charge.balance()) > 0) {
                    throw new IllegalArgumentException("Số tiền điều chỉnh vượt quá phân bổ, số dư chưa dùng hoặc dư nợ khoản thu.");
                }
            }
            default -> throw new IllegalArgumentException("Loại xử lý không hợp lệ.");
        }

        PeriodLock.requireOpenCharge(connection, source.chargeId());
        PeriodLock.requireOpen(connection, source.paidOn());
        PeriodLock.requireOpen(connection, effectiveDate);
        BigDecimal remaining = advance.remaining().add(cash).subtract(allocation);
        if (remaining.compareTo(advance.remaining()) != 0) {
            saveAdvance(connection, paymentId, charge.apartmentId(), advance, remaining);
        }
        try (var insert = connection.prepareStatement("""
                INSERT INTO payment_corrections(payment_id, kind, cash_delta, allocation_delta, effective_date,
                                                reason, recorded_by, idempotency_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setLong(1, paymentId);
            insert.setString(2, request.kind().name());
            insert.setBigDecimal(3, cash);
            insert.setBigDecimal(4, allocation);
            insert.setObject(5, effectiveDate);
            insert.setString(6, request.reason());
            insert.setLong(7, userId);
            insert.setString(8, request.idempotencyKey());
            insert.executeUpdate();
        }
        return findByKey(connection, request.idempotencyKey());
    }

    private static void requireAccountant(Connection connection, long userId) throws SQLException {
        try (var query = connection.prepareStatement("SELECT id FROM app_users WHERE id = ? AND active AND role = 'ACCOUNTANT' FOR SHARE")) {
            query.setLong(1, userId);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new SecurityException("Chỉ kế toán đang hoạt động mới có thể xử lý phiếu thu.");
            }
        }
    }

    private static Source loadSource(Connection connection, long paymentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT pm.charge_id, pm.amount, pm.paid_at, %s AS allocated,
                       EXISTS(SELECT 1 FROM payment_corrections WHERE payment_id = pm.id AND kind = 'REFUND') AS refunded,
                       EXISTS(SELECT 1 FROM payment_corrections WHERE payment_id = pm.id AND kind = 'VOID') AS voided
                FROM payments pm WHERE pm.id = ?
                """.formatted(AppRepository.EFFECTIVE_ALLOCATION))) {
            query.setLong(1, paymentId);
            try (var row = query.executeQuery()) {
                if (!row.next()) throw new IllegalArgumentException("Không tìm thấy phiếu thu.");
                return new Source(row.getLong("charge_id"), row.getBigDecimal("amount"), row.getBigDecimal("allocated"),
                        row.getObject("paid_at", LocalDate.class),
                        row.getBoolean("refunded"), row.getBoolean("voided"));
            }
        }
    }

    private static Advance lockAdvance(Connection connection, long paymentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT amount, remaining_amount FROM apartment_credits WHERE source_payment_id = ? FOR UPDATE
                """)) {
            query.setLong(1, paymentId);
            try (var row = query.executeQuery()) {
                return row.next() ? new Advance(row.getBigDecimal(1), row.getBigDecimal(2)) : new Advance(ZERO, ZERO);
            }
        }
    }

    private static void saveAdvance(Connection connection, long paymentId, long apartmentId, Advance advance,
                                    BigDecimal remaining) throws SQLException {
        BigDecimal total = advance.spent().add(remaining);
        if (total.signum() == 0) {
            // No application can reference an exhausted credit unless some amount was spent.
            try (var delete = connection.prepareStatement("DELETE FROM apartment_credits WHERE source_payment_id = ?")) {
                delete.setLong(1, paymentId);
                delete.executeUpdate();
            }
            return;
        }
        try (var update = connection.prepareStatement("""
                INSERT INTO apartment_credits(apartment_id, source_payment_id, amount, remaining_amount)
                VALUES (?, ?, ?, ?) AS saved
                ON DUPLICATE KEY UPDATE amount = saved.amount, remaining_amount = saved.remaining_amount
                """)) {
            update.setLong(1, apartmentId);
            update.setLong(2, paymentId);
            update.setBigDecimal(3, total);
            update.setBigDecimal(4, remaining);
            update.executeUpdate();
        }
    }

    private static boolean sameRequest(PaymentCorrection recorded, long paymentId, Request request, long userId) {
        if (recorded.paymentId() != paymentId || recorded.recordedBy() != userId || recorded.kind() != request.kind()
                || !recorded.reason().equals(request.reason())) return false;
        return switch (request.kind()) {
            case REFUND -> recorded.cashDelta().negate().compareTo(request.amount()) == 0
                    && recorded.effectiveDate().equals(request.refundDate());
            case ADJUSTMENT -> recorded.allocationDelta().compareTo(request.amount()) == 0;
            case VOID -> true;
        };
    }

    private static PaymentCorrection findByKey(Connection connection, String key) throws SQLException {
        try (var query = connection.prepareStatement("SELECT * FROM payment_corrections WHERE idempotency_key = ?")) {
            query.setString(1, key);
            try (var row = query.executeQuery()) {
                return row.next() ? read(row) : null;
            }
        }
    }

    static List<PaymentCorrection> list(Connection connection, long paymentId, long userId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT pc.* FROM payment_corrections pc
                JOIN payments pm ON pm.id = pc.payment_id
                JOIN charges c ON c.id = pm.charge_id
                JOIN app_users viewer ON viewer.id = ? AND viewer.active
                WHERE pc.payment_id = ? AND (viewer.role IN ('ADMIN', 'ACCOUNTANT')
                   OR (viewer.role = 'RESIDENT' AND viewer.apartment_id = c.apartment_id AND NOT EXISTS (
                       SELECT 1 FROM household_handovers h WHERE h.apartment_id = c.apartment_id AND pm.id <= h.last_payment)))
                ORDER BY pc.id DESC
                """)) {
            query.setLong(1, userId);
            query.setLong(2, paymentId);
            List<PaymentCorrection> history = new ArrayList<>();
            try (var row = query.executeQuery()) {
                while (row.next()) history.add(read(row));
            }
            return history;
        }
    }

    private static PaymentCorrection read(ResultSet row) throws SQLException {
        return new PaymentCorrection(row.getLong("id"), row.getLong("payment_id"), Kind.valueOf(row.getString("kind")),
                row.getBigDecimal("cash_delta"), row.getBigDecimal("allocation_delta"),
                row.getObject("effective_date", LocalDate.class), row.getString("reason"), row.getLong("recorded_by"),
                row.getObject("recorded_at", LocalDateTime.class));
    }
}
