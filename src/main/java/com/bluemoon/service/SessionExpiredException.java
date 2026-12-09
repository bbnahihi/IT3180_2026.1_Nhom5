package com.bluemoon.service;

import java.sql.SQLException;

public final class SessionExpiredException extends SQLException {
    public SessionExpiredException() {
        super("Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.");
    }
}
