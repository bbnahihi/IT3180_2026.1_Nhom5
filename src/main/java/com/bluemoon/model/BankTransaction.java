package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BankTransaction(long id, Input input, Long paymentId, Long chargeId, Long contributionId) {
    public boolean pending() {
        return paymentId == null && contributionId == null;
    }

    public String matchLabel() {
        if (contributionId != null) return "Đóng góp #" + contributionId;
        return pending() ? "Chờ xử lý" : "BM" + chargeId + " · Phiếu #" + paymentId;
    }

    public record Input(String reference, LocalDate date, BigDecimal amount, String payer, String description) {}
}
