package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.BankVariance.Item;
import com.bluemoon.model.BankVariance.Source;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MySqlBankVarianceTest {
    @Test
    void comparesMonthlyInflowsAndListsExceptionsEvenWhenTotalsAgree() throws Exception {
        String url = System.getenv("BLUEMOON_IT_BANK_VARIANCE_DB_URL");
        assumeTrue(url != null && !url.isBlank(), "Requires MySQL with temporary table privileges.");
        var database = new Database(url, System.getenv("BLUEMOON_IT_DB_USER"), System.getenv("BLUEMOON_IT_DB_PASSWORD"));
        try (var connection = database.openConnection(); var sql = connection.createStatement()) {
            // Session-local tables shadow any persistent tables, so these reads and writes use only fixtures.
            sql.execute("""
                    CREATE TEMPORARY TABLE payments (id BIGINT PRIMARY KEY, reference VARCHAR(120), paid_at TIMESTAMP,
                        amount DECIMAL(15, 0), method VARCHAR(20))
                    """);
            sql.execute("CREATE TEMPORARY TABLE payment_corrections (payment_id BIGINT, kind VARCHAR(20))");
            sql.execute("""
                    CREATE TEMPORARY TABLE bank_transactions (id BIGINT PRIMARY KEY, reference VARCHAR(120), booked_on DATE,
                        amount DECIMAL(15, 0), payment_id BIGINT UNIQUE)
                    """);
            sql.execute("""
                    CREATE TEMPORARY TABLE contributions (id BIGINT PRIMARY KEY, reference VARCHAR(120), received_on DATE,
                        amount DECIMAL(15, 0), method VARCHAR(20))
                    """);
            sql.executeUpdate("""
                    INSERT INTO payments VALUES
                    (1, 'MATCH', '2024-03-01 00:00:00', 300, 'BANK_TRANSFER'),
                    (2, 'RECEIPT', '2024-03-31 23:59:59', 80, 'BANK_TRANSFER'),
                    (3, 'VOIDED', '2024-03-07 00:00:00', 10, 'BANK_TRANSFER'),
                    (4, 'CASH', '2024-03-12 00:00:00', 500, 'CASH'),
                    (5, 'NEXT', '2024-04-01 00:00:00', 60, 'BANK_TRANSFER'),
                    (6, 'DIFFERENT', '2024-03-15 00:00:00', 30, 'BANK_TRANSFER'),
                    (7, 'PREVIOUS', '2024-02-29 23:59:59', 40, 'BANK_TRANSFER')
                    """);
            sql.executeUpdate("INSERT INTO payment_corrections VALUES (1, 'REFUND'), (3, 'VOID')");
            sql.executeUpdate("""
                    INSERT INTO bank_transactions VALUES
                    (11, 'MATCH', '2024-03-01', 300, 1),
                    (12, 'BANK', '2024-03-31', 90, NULL),
                    (13, 'VOIDED', '2024-03-07', 10, 3),
                    (14, 'DIFFERENT', '2024-03-15', 40, 6),
                    (15, 'PREVIOUS', '2024-02-29', 40, 7)
                    """);
            sql.executeUpdate("""
                    INSERT INTO contributions VALUES
                    (1, NULL, '2024-03-25', 30, 'BANK_TRANSFER'),
                    (2, 'CASH-CONTRIBUTION', '2024-03-31', 50, 'CASH')
                    """);

            sql.execute("ALTER TABLE bank_transactions ADD contribution_id BIGINT NULL UNIQUE");
            sql.executeUpdate("INSERT INTO contributions VALUES (7, ' fund ', '2024-02-29', 50, 'BANK_TRANSFER')");
            sql.executeUpdate("INSERT INTO bank_transactions VALUES (16, 'FUND', '2024-02-29', 50, NULL, 7)");
            sql.execute("ALTER TABLE bank_transactions ADD description VARCHAR(500) NOT NULL DEFAULT ''");
            sql.execute("CREATE TEMPORARY TABLE transfer_submissions (payment_id BIGINT, charge_id BIGINT, reference VARCHAR(120), status VARCHAR(20))");
            var february = BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 2));
            assertEquals(2, february.recognizedCount());
            assertEquals(new BigDecimal("90"), february.recognizedTotal());
            assertTrue(february.exceptions().isEmpty(), "A payment and a contribution may have the same numeric id");
            sql.executeUpdate("UPDATE bank_transactions SET reference = 'OTHER' WHERE id = 16");
            assertEquals(List.of(Source.STATEMENT, Source.CONTRIBUTION),
                    BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 2)).exceptions().stream()
                            .map(Item::source).toList());
            sql.executeUpdate("UPDATE bank_transactions SET reference = 'FUND' WHERE id = 16");

            var march = BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 3));
            assertEquals(4, march.importedCount());
            assertEquals(new BigDecimal("440"), march.importedTotal());
            assertEquals(4, march.recognizedCount());
            assertEquals(new BigDecimal("440"), march.recognizedTotal());
            assertEquals(BigDecimal.ZERO, march.difference().orElseThrow());
            assertEquals(List.of(13L, 14L, 12L), march.exceptions().stream()
                    .filter(item -> item.source() == Source.STATEMENT).map(Item::id).toList());
            assertEquals(List.of(6L, 2L), march.exceptions().stream()
                    .filter(item -> item.source() == Source.RECEIPT).map(Item::id).toList());
            assertEquals(List.of(1L), march.exceptions().stream()
                    .filter(item -> item.source() == Source.CONTRIBUTION).map(Item::id).toList());
            assertEquals(3L, march.exceptions().getFirst().linkedReceiptId());

            sql.executeUpdate("UPDATE bank_transactions SET booked_on = '2024-03-02', amount = 310 WHERE id = 11");
            var mismatchedDate = BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 3));
            assertEquals(new BigDecimal("10"), mismatchedDate.difference().orElseThrow());
            assertEquals(1L, mismatchedDate.exceptions().getFirst().linkedReceiptId());
            sql.executeUpdate("UPDATE bank_transactions SET booked_on = '2024-03-01', amount = 300 WHERE id = 11");
            sql.executeUpdate("DELETE FROM bank_transactions WHERE id = 14");
            assertEquals(new BigDecimal("-40"), BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 3))
                    .difference().orElseThrow());
            assertTrue(BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 2)).exceptions().isEmpty());
            var april = BankTransactionRepository.readVariance(connection, YearMonth.of(2024, 4));
            assertEquals(0, april.importedCount());
            assertTrue(april.difference().isEmpty());
            assertEquals(new BigDecimal("60"), april.recognizedTotal());
            assertEquals(List.of("NEXT"), april.exceptions().stream().map(Item::reference).toList());
        }
    }
}
