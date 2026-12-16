package com.bluemoon.service;

import static com.bluemoon.model.Domain.VIETNAM;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.ContributionRecord;
import com.bluemoon.model.Domain.PaymentMethod;
import com.bluemoon.model.Domain.Role;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

public final class ContributionService {
    private final AppRepository repository;

    public ContributionService(AppRepository repository) {
        this.repository = repository;
    }

    public List<ContributionRecord> list(AppUser user) throws SQLException {
        return list(user, null);
    }

    public List<ContributionRecord> list(AppUser user, Long feeTypeId) throws SQLException {
        AccessRules.requireSignedIn(user);
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return List.of();
        return repository.listContributions(feeTypeId, apartmentId);
    }

    public void record(AppUser user, Contribution contribution) throws SQLException {
        AccessRules.requireRole(user, Role.ACCOUNTANT);
        if (contribution == null || contribution.amount() == null || contribution.amount().signum() <= 0
                || contribution.amount().stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Số tiền đóng góp phải là số nguyên VND dương.");
        }
        if (contribution.receivedOn() == null || contribution.receivedOn().isAfter(LocalDate.now(VIETNAM))) {
            throw new IllegalArgumentException("Ngày nhận không được lớn hơn ngày hiện tại.");
        }
        if (contribution.method() == null) throw new IllegalArgumentException("Chọn hình thức nhận tiền.");
        if (contribution.method() == PaymentMethod.BANK_TRANSFER
                && (contribution.reference() == null || contribution.reference().isBlank())) {
            throw new IllegalArgumentException("Hãy nhập mã giao dịch chuyển khoản.");
        }
        if (contribution.reference() != null && contribution.reference().strip().length() > 120) {
            throw new IllegalArgumentException("Mã giao dịch tối đa 120 ký tự.");
        }
        if (contribution.note() != null && contribution.note().length() > 500) {
            throw new IllegalArgumentException("Ghi chú tối đa 500 ký tự.");
        }
        repository.recordContribution(contribution, user.id());
    }
}
