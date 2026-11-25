package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.PasswordResetEvent;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.UserAccount;
import org.mindrot.jbcrypt.BCrypt;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

public final class AccountService {
    private final AppRepository repository;

    public AccountService(AppRepository repository) {
        this.repository = repository;
    }

    public AppUser createInitialAdmin(String username, String displayName, String password,
                                      String confirmation) throws SQLException {
        String normalizedUsername = normalizeUsername(username);
        validateDisplayName(displayName);
        validatePassword(password, confirmation);
        return repository.createInitialAdmin(normalizedUsername, BCrypt.hashpw(password, BCrypt.gensalt(10)),
                displayName.trim());
    }

    public AppUser createInitialAdmin(String username, String displayName, String email, String phone,
                                      String password, String confirmation) throws SQLException {
        String normalizedUsername = normalizeUsername(username);
        ContactInfo contacts = ContactInfo.normalizeContacts(email, phone);
        validateDisplayName(displayName);
        validatePassword(password, confirmation);
        try {
            return repository.createInitialAdmin(normalizedUsername, BCrypt.hashpw(password, BCrypt.gensalt(10)),
                    displayName.trim(), contacts.email(), contacts.phone());
        } catch (SQLException exception) {
            if ("23000".equals(exception.getSQLState())) {
                throw new IllegalArgumentException("Tên tài khoản, email hoặc số điện thoại đã được sử dụng.", exception);
            }
            throw exception;
        }
    }

    public List<UserAccount> list(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        return repository.listUserAccounts();
    }

    public void create(AppUser user, String username, String displayName, Role role,
                       String password, String confirmation) throws SQLException {
        createInternal(user, username, displayName, role, null, null, null,
                password, confirmation, false);
    }

    public void create(AppUser user, String username, String displayName, Role role, Long apartmentId,
                       String password, String confirmation) throws SQLException {
        createInternal(user, username, displayName, role, apartmentId, null, null,
                password, confirmation, false);
    }

    public void create(AppUser user, String username, String displayName, Role role, Long apartmentId,
                       String email, String phone, String password, String confirmation) throws SQLException {
        createInternal(user, username, displayName, role, apartmentId, email, phone,
                password, confirmation, true);
    }

    private void createInternal(AppUser user, String username, String displayName, Role role, Long apartmentId,
                                String email, String phone, String password, String confirmation,
                                boolean requireContact) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        String normalizedUsername = normalizeUsername(username);
        ContactInfo contacts = requireContact ? ContactInfo.normalizeContacts(email, phone)
                : new ContactInfo(null, null);
        validateDisplayName(displayName);
        validatePassword(password, confirmation);
        if (role == null) throw new IllegalArgumentException("Chọn vai trò cho tài khoản.");
        if (role == Role.RESIDENT && apartmentId == null) {
            throw new IllegalArgumentException("Tài khoản người dùng phải gắn với một căn hộ.");
        }
        if (role != Role.RESIDENT) apartmentId = null;
        try {
            repository.createUser(normalizedUsername, BCrypt.hashpw(password, BCrypt.gensalt(10)), displayName.trim(), role,
                    apartmentId, contacts.email(), contacts.phone());
        } catch (SQLException exception) {
            if ("23000".equals(exception.getSQLState())) {
                throw new IllegalArgumentException("Tên tài khoản, email hoặc số điện thoại đã được sử dụng.", exception);
            }
            throw exception;
        }
    }

    private static String normalizeUsername(String username) {
        String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9._-]{3,64}")) {
            throw new IllegalArgumentException("Tên đăng nhập gồm 3 đến 64 ký tự chữ thường, số, dấu chấm, gạch ngang hoặc gạch dưới.");
        }
        return normalized;
    }

    private static void validateDisplayName(String displayName) {
        if (displayName == null || displayName.trim().length() < 2 || displayName.trim().length() > 120) {
            throw new IllegalArgumentException("Tên hiển thị cần có từ 2 đến 120 ký tự.");
        }
    }

    public void changePassword(AppUser user, String currentPassword, String newPassword,
                               String confirmation) throws SQLException {
        AccessRules.requireSignedIn(user);
        String hash = repository.findPasswordHash(user.id());
        if (hash == null || currentPassword == null || !BCrypt.checkpw(currentPassword, hash)) {
            throw new IllegalArgumentException("Mật khẩu hiện tại chưa đúng.");
        }
        validatePassword(newPassword, confirmation);
        if (BCrypt.checkpw(newPassword, hash)) {
            throw new IllegalArgumentException("Mật khẩu mới cần khác mật khẩu hiện tại.");
        }
        repository.updatePassword(user.id(), BCrypt.hashpw(newPassword, BCrypt.gensalt(10)));
    }

    public void resetPassword(AppUser user, long targetUserId, String currentPassword,
                              String newPassword, String confirmation) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        if (targetUserId == user.id()) {
            throw new IllegalArgumentException("Dùng Đổi mật khẩu cho tài khoản của bạn.");
        }
        validatePassword(newPassword, confirmation);
        AppUser administrator = requireAdministratorPassword(user, currentPassword);
        repository.resetPassword(administrator, targetUserId, BCrypt.hashpw(newPassword, BCrypt.gensalt(10)));
    }

    public void setActive(AppUser user, long targetUserId, boolean active, String currentPassword) throws SQLException {
        AppUser administrator = requireAdministratorPassword(user, currentPassword);
        repository.setUserActive(administrator, targetUserId, active);
    }

    public void changeRole(AppUser user, long targetUserId, Role role, Long apartmentId,
                           String currentPassword) throws SQLException {
        AppUser administrator = requireAdministratorPassword(user, currentPassword);
        if (role == null) throw new IllegalArgumentException("Chọn vai trò cho tài khoản.");
        if (role == Role.RESIDENT && apartmentId == null) {
            throw new IllegalArgumentException("Tài khoản cư dân phải gắn với một căn hộ.");
        }
        repository.changeUserRole(administrator, targetUserId, role, role == Role.RESIDENT ? apartmentId : null);
    }

    public List<PasswordResetEvent> resetHistory(AppUser user, long targetUserId) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        return repository.listPasswordResets(targetUserId);
    }

    public void verifyRecoveryPhone(AppUser user, long targetUserId, String nationalId, String phone,
                                    String currentPassword) throws SQLException {
        requireAdministratorPassword(user, currentPassword);
        String normalizedId = nationalId == null ? "" : nationalId.strip();
        if (!normalizedId.matches("[0-9]{9}|[0-9]{12}")) {
            throw new IllegalArgumentException("CCCD/CMND phải gồm 9 hoặc 12 chữ số.");
        }
        repository.verifyRecoveryPhone(targetUserId, normalizedId, ContactInfo.normalizePhone(phone));
    }

    public void revokeRecoveryPhone(AppUser user, long targetUserId, String currentPassword) throws SQLException {
        requireAdministratorPassword(user, currentPassword);
        repository.revokeRecoveryPhone(targetUserId);
    }

    private AppUser requireAdministratorPassword(AppUser user, String currentPassword) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        AppUser verified = new AuthService(repository).reauthenticate(user.id(), currentPassword);
        if (verified == null) {
            throw new IllegalArgumentException("Mật khẩu quản trị chưa đúng.");
        }
        AccessRules.requireRole(verified, Role.ADMIN);
        if (user.session() != null && user.session().version() != verified.session().version()) {
            throw new SecurityException("Phiên quản trị đã hết hiệu lực. Vui lòng đăng nhập lại.");
        }
        return verified;
    }

    public static void validatePassword(String password, String confirmation) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Mật khẩu quá ngắn. Vui lòng chọn mật khẩu dài hơn.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu quá dài. Vui lòng chọn mật khẩu ngắn hơn.");
        }
        if (!password.equals(confirmation)) {
            throw new IllegalArgumentException("Mật khẩu xác nhận chưa khớp.");
        }
    }
}
