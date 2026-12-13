package com.bluemoon.service;

public final class HouseholdHeadExistsException extends IllegalArgumentException {
    private final String headName;

    public HouseholdHeadExistsException(String headName) {
        super("Hộ đã có chủ hộ. Chỉ chọn đồng ý thay chủ hộ nếu muốn chuyển chủ hộ hiện tại sang quan hệ Khác.");
        this.headName = headName;
    }

    public String headName() {
        return headName;
    }
}
