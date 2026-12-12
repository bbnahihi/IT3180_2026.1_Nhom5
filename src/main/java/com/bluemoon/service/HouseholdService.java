package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.dao.HouseholdRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public final class HouseholdService {
    public record Candidate(long apartmentId, String code, long residentId, String name) {
        @Override public String toString() { return code + " · " + name + " (#" + residentId + ")"; }
    }

    private final HouseholdRepository repository;
    private final AuthService auth;

    public HouseholdService(Database database) {
        repository = new HouseholdRepository(database);
        auth = new AuthService(new AppRepository(database));
    }

    public List<Candidate> candidates(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.RESIDENT);
        if (user.session() == null) throw new SessionExpiredException();
        return repository.candidates(user);
    }

    public void create(AppUser user, long residentId, String phone, String current) throws SQLException {
        var actor = verify(user, Role.RESIDENT, current);
        String normalized = ContactInfo.normalizePhone(phone);
        // Nobody receives an initial password. The resident sets one using their own verified OTP.
        String hash = BCrypt.hashpw(UUID.randomUUID().toString(), BCrypt.gensalt(10));
        try {
            repository.create(actor, residentId, normalized, hash);
        } catch (SQLException error) {
            if (error.getErrorCode() == 1062) throw new IllegalArgumentException("Hồ sơ hoặc số điện thoại đã được sử dụng.");
            throw error;
        }
    }

    public void handover(AppUser user, long apartmentId, long residentId, String current) throws SQLException {
        repository.handover(verify(user, Role.ADMIN, current), apartmentId, residentId);
    }

    private AppUser verify(AppUser user, Role role, String current) throws SQLException {
        AccessRules.requireRole(user, role);
        if (user.session() == null) throw new SessionExpiredException();
        AppUser actor;
        try {
            actor = auth.reauthenticate(user.id(), current);
        } catch (AccountLockedException locked) {
            throw new IllegalArgumentException(locked.getMessage());
        }
        if (actor == null) throw new IllegalArgumentException("Mật khẩu hiện tại chưa đúng.");
        if (actor.role() != role || actor.session().version() != user.session().version()) throw new SessionExpiredException();
        return actor;
    }
}
