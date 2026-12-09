package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ResidentNotice(long periodId, String period, String apartmentCode, Kind kind, BigDecimal amount,
                             LocalDate dueOn, Instant sentAt, String sender, Long paymentId) {
    public enum Kind { FEE_NOTICE, DEBT_REMINDER, PAYMENT_RECEIVED }

    public record Target(long apartmentId, String apartmentCode, String householdName, BigDecimal amount) {}

    public record Schedule(boolean enabled, int intervalDays, LocalDate lastRun) {}

    public enum EmailStatus { QUEUED, SENDING, ACCEPTED, FAILED, UNKNOWN, SIMULATED }

    public record EmailQueueResult(int inApp, int queued, int missingContact) {}

    public record EmailDelivery(long id, String address, String apartmentCode, String period,
                                BigDecimal amount, LocalDate dueOn) {}

    public record EmailAttempt(String apartmentCode, String period, String address, EmailStatus status,
                               Instant queuedAt, Instant finishedAt, String sender) {}
}
