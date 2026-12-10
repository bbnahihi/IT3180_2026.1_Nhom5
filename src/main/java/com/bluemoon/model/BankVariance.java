package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

public record BankVariance(YearMonth month, int importedCount, BigDecimal importedTotal,
                           int recognizedCount, BigDecimal recognizedTotal, List<Item> exceptions) {
    public BankVariance {
        exceptions = List.copyOf(exceptions);
    }

    public Optional<BigDecimal> difference() {
        return importedCount == 0 ? Optional.empty() : Optional.of(importedTotal.subtract(recognizedTotal));
    }

    public enum Source { STATEMENT, RECEIPT, CONTRIBUTION }

    public record Item(Source source, long id, String reference, LocalDate date, BigDecimal amount,
                       Long linkedReceiptId, Long linkedContributionId) {
        public String status() {
            if (source != Source.STATEMENT) return "Chưa có dòng sao kê khớp";
            if (linkedContributionId != null) return "Kiểm tra đóng góp #" + linkedContributionId;
            return linkedReceiptId == null ? "Chưa ghép khoản thu" : "Kiểm tra phiếu #" + linkedReceiptId;
        }
    }
}
