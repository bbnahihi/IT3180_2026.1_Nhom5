package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.LoginCredential;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.SQLException;
public final class AuthService {
    private final AppRepository repository;

    public AuthService(AppRepository repository) {
        this.repository = repository;
    }

    public AppUser login(String identifier, String password) throws SQLException {
        if (identifier == null || identifier.isBlank() || password == null || password.isEmpty()) return null;
        return authenticate(repository.findLoginCredential(ContactInfo.normalizeLoginIdentifier(identifier)), password);
    }

    AppUser reauthenticate(long userId, String password) throws SQLException {
        if (password == null || password.isEmpty()) return null;
        return authenticate(repository.findLoginCredential(userId), password);
    }

    private AppUser authenticate(LoginCredential credential, String password) throws SQLException {
        if (credential == null) return null;
        if (credential.loginLocked()) throw new AccountLockedException();
        if (!BCrypt.checkpw(password, credential.passwordHash())) {
            if (repository.recordLoginFailure(credential.user().id())) throw new AccountLockedException();
            return null;
        }
        AppUser user = credential.user();
        if (!user.session().validator().isCurrent(user)) return null;
        repository.resetLoginFailures(user.id());
        return user;
    }
}
