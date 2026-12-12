package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.dao.FacilitiesRepository;
import com.bluemoon.dao.FacilitiesRepository.*;
import com.bluemoon.model.Domain.AppUser;

import java.sql.SQLException;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Objects;

import static com.bluemoon.model.Domain.Role.*;

public final class FacilitiesService {
    private final FacilitiesRepository repository;

    public FacilitiesService(Database database) { repository = new FacilitiesRepository(database); }

    public Register cards(AppUser user) throws SQLException {
        AccessRules.requireRole(user, ADMIN);
        return repository.cards(user);
    }

    public void issue(AppUser user, long apartment, String code) throws SQLException {
        AccessRules.requireRole(user, ADMIN);
        if (apartment <= 0) throw new IllegalArgumentException("Chọn căn hộ.");
        String value = code == null ? "" : code.strip();
        if (!value.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,39}")) {
            throw new IllegalArgumentException("Mã thẻ gồm 1–40 ký tự chữ Latin, số, dấu chấm hoặc gạch nối, bắt đầu bằng chữ hoặc số.");
        }
        try {
            repository.issue(user, apartment, value.toUpperCase(Locale.ROOT));
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) throw new IllegalArgumentException("Mã thẻ đã tồn tại.");
            throw ex;
        }
    }

    public void changeStatus(AppUser user, long id, Status original, Status status) throws SQLException {
        AccessRules.requireRole(user, ADMIN);
        if (id <= 0 || original == null || status == null || original == status) {
            throw new IllegalArgumentException("Chọn thẻ và trạng thái mới.");
        }
        repository.changeStatus(user, id, original, status);
    }

    public void addContractor(AppUser user, String name, String service, String phone) throws SQLException {
        AccessRules.requireAnyRole(user, ADMIN, ACCOUNTANT);
        if (name == null || name.isBlank() || name.strip().length() > 120
                || service == null || service.isBlank() || service.strip().length() > 100) {
            throw new IllegalArgumentException("Nhập tên nhà thầu (tối đa 120 ký tự) và dịch vụ (tối đa 100 ký tự).");
        }
        try {
            repository.addContractor(user, name.strip(), service.strip(),
                    phone == null || phone.isBlank() ? null : ContactInfo.normalizePhone(phone));
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) throw new IllegalArgumentException("Nhà thầu đã có dịch vụ này.");
            throw ex;
        }
    }

    public Monthly monthly(AppUser user, YearMonth month) throws SQLException {
        AccessRules.requireAnyRole(user, ADMIN, ACCOUNTANT);
        requireMonth(month);
        return repository.monthly(user, month);
    }

    public void associate(AppUser user, YearMonth month, long expense, Long original, Long contractor) throws SQLException {
        AccessRules.requireRole(user, ACCOUNTANT);
        requireMonth(month);
        if (expense <= 0 || (original != null && original <= 0) || (contractor != null && contractor <= 0)
                || Objects.equals(original, contractor)) throw new IllegalArgumentException("Chọn khoản chi và thay đổi liên kết.");
        repository.associate(user, month, expense, original, contractor);
    }

    private static void requireMonth(YearMonth month) {
        if (month == null || month.getYear() < 1000 || month.getYear() > 9999) {
            throw new IllegalArgumentException("Tháng đối soát không hợp lệ.");
        }
    }
}
