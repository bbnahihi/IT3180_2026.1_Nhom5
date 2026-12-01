package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AnnualFeeEntry(long receiptId, LocalDate date, String apartmentCode, String feeName,
                             String period, BigDecimal amount, Kind kind) {
    public enum Kind { RECEIPT, REFUND, VOID }
}
