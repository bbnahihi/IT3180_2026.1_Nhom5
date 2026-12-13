package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.dao.LateFeeRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

public final class LateFeeService {
    private final LateFeeRepository repository;

    public LateFeeService(Database database) {
        repository = new LateFeeRepository(database);
    }

    public record Terms(int grace, BigDecimal rate, LocalDate start, String reference) {
        public Terms {
            if (grace < 0 || start == null || start.getYear() < 1000 || start.getYear() > 9999
                    || rate == null || rate.signum() <= 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0
                    || rate.scale() > 6) throw new IllegalArgumentException("Kiểm tra ngày áp dụng, số ngày ân hạn và lãi suất năm (trên 0 đến 100%).");
            reference = required(reference, "văn bản phê duyệt");
        }

        static Terms parse(String grace, String rate, LocalDate start, String reference) {
            if (grace == null || !grace.strip().matches("[0-9]{1,7}") || rate == null
                    || !rate.strip().matches("[0-9]{1,3}([.,][0-9]{1,6})?")) {
                throw new IllegalArgumentException("Nhập số ngày ân hạn nguyên và lãi suất năm có tối đa 6 chữ số thập phân.");
            }
            return new Terms(Integer.parseInt(grace.strip()), new BigDecimal(rate.strip().replace(',', '.')), start, reference);
        }

        public int days(LocalDate due, LocalDate today) {
            long overdue = ChronoUnit.DAYS.between(due, today) - grace;
            return Math.toIntExact(Math.max(0, Math.min(overdue, ChronoUnit.DAYS.between(start, today) + 1)));
        }

        public BigDecimal interest(BigDecimal principal, int days) {
            return principal.multiply(rate).multiply(BigDecimal.valueOf(days))
                    .divide(BigDecimal.valueOf(36500), 0, RoundingMode.HALF_UP);
        }
    }

    public record Policy(long id, long feeId, Terms terms, boolean automatic) {}
    public record Preview(long source, String apartment, YearMonth month, LocalDate due, BigDecimal principal,
                          int days, BigDecimal amount, LocalDate today, Long target, long policyId) {
        public String token() {
            return source + "/" + policyId + "/" + today + "/" + due + "/" + principal + "/" + days + "/" + amount
                    + "/" + target + "/" + month + "/" + apartment;
        }
        public boolean canPost() { return target != null && amount.precision() <= 13; }
    }
    public record Decision(long source, String apartment, LocalDateTime time, String actor, BigDecimal principal,
                           int days, BigDecimal amount, String reference, Long posted, String reason, boolean automatic) {
        public String outcome() {
            if (posted == null) return "Miễn · " + reason;
            return (automatic ? "Tự ghi khi phát hành BM" : "Đã ghi BM") + posted;
        }
    }
    public record Review(Long feeId, Policy policy, LocalDate today, List<Preview> previews, List<Decision> history) {}

    public Review review(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        return repository.review(user);
    }

    public void enable(AppUser user, long fee, String grace, String rate, LocalDate start, String reference) throws SQLException {
        enable(user, fee, grace, rate, start, reference, false);
    }

    public void enable(AppUser user, long fee, String grace, String rate, LocalDate start, String reference,
                       boolean automatic) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        repository.changePolicy(user, fee, Terms.parse(grace, rate, start, reference), automatic);
    }

    public void disable(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        repository.changePolicy(user, null, null, false);
    }

    public void post(AppUser user, long source, String token) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        repository.decide(user, source, token, null);
    }

    public void waive(AppUser user, long source, String token, String reason) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        repository.decide(user, source, token, required(reason, "lý do miễn lãi"));
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank() || value.strip().length() > 255) {
            throw new IllegalArgumentException("Nhập " + field + " (tối đa 255 ký tự).");
        }
        return value.strip();
    }
}
