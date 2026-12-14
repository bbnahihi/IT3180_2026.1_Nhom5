package com.bluemoon.service;

import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;

import java.sql.SQLException;
import java.util.Arrays;

public final class AccessRules {
    private AccessRules() {}

    public static void requireSignedIn(AppUser user) throws SQLException {
        if (user == null || user.role() == null) throw new SecurityException("Vui lòng đăng nhập để tiếp tục.");
        if (user.session() != null && !user.session().validator().isCurrent(user)) {
            throw new SessionExpiredException();
        }
    }

    public static void requireRole(AppUser user, Role role) throws SQLException {
        requireSignedIn(user);
        if (user.role() != role) throw new SecurityException("Tài khoản không có quyền thực hiện thao tác này.");
    }

    public static void requireAnyRole(AppUser user, Role... roles) throws SQLException {
        requireSignedIn(user);
        if (roles == null || Arrays.stream(roles).noneMatch(role -> role == user.role())) {
            throw new SecurityException("Tài khoản không có quyền thực hiện thao tác này.");
        }
    }
}
