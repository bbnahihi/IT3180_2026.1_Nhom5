package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ResidentNotice(long periodId, String period, String apartmentCode, Kind kind, BigDecimal amount,
                             LocalDate dueOn, Instant sentAt, String sender, Long paymentId) {
    public enum Kind { FEE_NOTICE, DEBT_REMINDER, PAYMENT_RECEIVED }

    public record Target(long apartmentId, String apartmentCode, String householdName, BigDecimal amount) {}

    public record Schedule(boolean enabled, int intervalDays, LocalDate lastRun) {}
}
