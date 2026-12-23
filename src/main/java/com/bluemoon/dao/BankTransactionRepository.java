package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.BankTransaction.Input;
import com.bluemoon.model.BankTransaction.TransferMatch;
import com.bluemoon.model.BankVariance;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.PaymentMethod;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Pattern;

public final class BankTransactionRepository {
    private static final Pattern CHARGE_REFERENCE = Pattern.compile("(?i)(?<![A-Z0-9])BM([1-9][0-9]{0,18})(?![A-Z0-9])");
    private static final String SELECT = """
            SELECT b.id, b.reference, b.booked_on, b.amount, b.payer_name, b.description, b.payment_id, p.charge_id, b.contribution_id
            FROM bank_transactions b LEFT JOIN payments p ON p.id = b.payment_id
            """;
    private final Database database;

    public BankTransactionRepository(Database database) {
        this.database = database;
    }

    public List<BankTransaction> list() throws SQLException {
        List<BankTransaction> rows = new ArrayList<>();
        try (var connection = database.openConnection(); var query = connection.createStatement();
             var result = query.executeQuery(SELECT + " ORDER BY b.booked_on DESC, b.id DESC")) {
            var matches = suggestions(connection);
            while (result.next()) rows.add(read(result, matches.statements.get(result.getLong("id"))));
        }
        return rows;
    }

    public AppRepository.Page<BankTransaction> page(boolean pending, AppRepository.PageRequest page) throws SQLException {
        var params = new ArrayList<Object>();
        String sql = "WITH filtered AS (" + SELECT
                + (pending ? " WHERE b.payment_id IS NULL AND b.contribution_id IS NULL" : "") + ") "
                + AppRepository.selectFiltered("COUNT(*) AS total_rows", "booked_on DESC, id DESC", page, false, params);
        var rows = new ArrayList<BankTransaction>();
        try (var connection = database.openConnection(); var query = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) query.setObject(i + 1, params.get(i));
            try (var result = query.executeQuery()) {
                result.next();
                long total = result.getLong("total_rows");
                var matches = suggestions(connection);
                do {
                    if (result.getObject("id") != null) rows.add(read(result, matches.statements.get(result.getLong("id"))));
                } while (result.next());
                return new AppRepository.Page<>(rows, total);
            }
        }
    }

    public BankVariance variance(YearMonth month) throws SQLException {
        try (var connection = database.openConnection()) {
            // Import and matching may commit between reads, so compare one consistent snapshot.
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            var result = readVariance(connection, month);
            connection.commit();
            return result;
        }
    }

    static BankVariance readVariance(Connection connection, YearMonth month) throws SQLException {
        LocalDate start = month.atDay(1);
        LocalDate end = start.plusMonths(1);
        record Link(Long payment, Long contribution) {}
        var unmatched = new HashMap<Link, BankVariance.Item>();
        try (var query = connection.prepareStatement("""
                SELECT p.id, p.reference, p.paid_at, p.amount
                FROM payments p
                WHERE p.method = 'BANK_TRANSFER' AND p.paid_at >= ? AND p.paid_at < ?
                  AND NOT EXISTS (SELECT 1 FROM payment_corrections c WHERE c.payment_id = p.id AND c.kind = 'VOID')
                """)) {
            query.setObject(1, start.atStartOfDay());
            query.setObject(2, end.atStartOfDay());
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    var item = varianceItem(result, BankVariance.Source.RECEIPT,
                            result.getObject("paid_at", LocalDate.class), null, null);
                    unmatched.put(new Link(item.id(), null), item);
                }
            }
        }
        try (var query = connection.prepareStatement("""
                SELECT id, reference, received_on, amount FROM contributions
                WHERE method = 'BANK_TRANSFER' AND received_on >= ? AND received_on < ?
                """)) {
            query.setObject(1, start);
            query.setObject(2, end);
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    var item = varianceItem(result, BankVariance.Source.CONTRIBUTION,
                            result.getObject("received_on", LocalDate.class), null, null);
                    unmatched.put(new Link(null, item.id()), item);
                }
            }
        }
        int recognizedCount = unmatched.size();
        BigDecimal recognizedTotal = unmatched.values().stream().map(BankVariance.Item::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int importedCount = 0;
        BigDecimal importedTotal = BigDecimal.ZERO;
        var exceptions = new ArrayList<BankVariance.Item>();
        try (var query = connection.prepareStatement("""
                SELECT b.id, b.reference, b.booked_on, b.amount, b.payment_id, b.contribution_id,
                       b.description, s.charge_id AS reported_charge, s.reference AS reported_reference
                FROM bank_transactions b LEFT JOIN transfer_submissions s
                  ON s.payment_id = b.payment_id AND s.status = 'CONFIRMED'
                WHERE b.booked_on >= ? AND b.booked_on < ?
                """)) {
            query.setObject(1, start);
            query.setObject(2, end);
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    var link = new Link(result.getObject("payment_id", Long.class), result.getObject("contribution_id", Long.class));
                    var item = varianceItem(result, BankVariance.Source.STATEMENT,
                            result.getObject("booked_on", LocalDate.class), link.payment(), link.contribution());
                    importedCount++;
                    importedTotal = importedTotal.add(item.amount());
                    var receipt = unmatched.get(link);
                    Long reportedCharge = result.getObject("reported_charge", Long.class);
                    boolean linkedReport = reportedCharge != null && reportedCharge.equals(chargeFromDescription(result.getString("description")))
                            && receipt != null && result.getString("reported_reference").equalsIgnoreCase(receipt.reference());
                    // Bank credit can land up to three days after the reported transfer date.
                    boolean receiptDay = receipt != null && (item.date().equals(receipt.date())
                            || (linkedReport && Math.abs(ChronoUnit.DAYS.between(receipt.date(), item.date())) <= 3));
                    if (receiptDay && item.amount().compareTo(receipt.amount()) == 0 && receipt.reference() != null
                            && (linkedReport || item.reference().strip().equalsIgnoreCase(receipt.reference().strip()))) {
                        unmatched.remove(link);
                    } else {
                        exceptions.add(item);
                    }
                }
            }
        }
        exceptions.addAll(unmatched.values());
        exceptions.sort(Comparator.comparing(BankVariance.Item::source)
                .thenComparing(BankVariance.Item::date).thenComparingLong(BankVariance.Item::id));
        return new BankVariance(month, importedCount, importedTotal, recognizedCount, recognizedTotal, exceptions);
    }

    private static BankVariance.Item varianceItem(ResultSet result, BankVariance.Source source, LocalDate date,
                                                  Long linkedReceiptId, Long linkedContributionId) throws SQLException {
        return new BankVariance.Item(source, result.getLong("id"), result.getString("reference"),
                date, result.getBigDecimal("amount"), linkedReceiptId, linkedContributionId);
    }

    public int importRows(List<Input> inputs, long accountantId) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            // Lock overlapping batches in a stable order, but apply charges in statement order.
            var references = inputs.stream().map(Input::reference).sorted(String.CASE_INSENSITIVE_ORDER).distinct().toList();
            for (String reference : references) AppRepository.lockReference(connection, reference);
            int inserted = 0;
            for (Input input : inputs) {
                var existing = byReference(connection, input.reference());
                if (existing != null) {
                    var previous = existing.input();
                    if (!previous.date().equals(input.date()) || previous.amount().compareTo(input.amount()) != 0
                            || !previous.payer().equals(input.payer()) || !previous.description().equals(input.description())) {
                        throw new IllegalArgumentException("Dữ liệu sao kê khác với giao dịch đã nhập: " + input.reference());
                    }
                    if (existing.pending() && hasPaymentReference(connection, input.reference())) {
                        linkExisting(connection, existing.id(), input, accountantId);
                    }
                    continue;
                }
                PeriodLock.requireOpen(connection, input.date());
                long id = insert(connection, input, accountantId);
                inserted++;
                var contribution = contribution(connection, input.reference());
                if (contribution != null) {
                    if (contribution.matches(input) && !hasPaymentReference(connection, input.reference())) {
                        link(connection, id, accountantId, null, contribution.id());
                    }
                    // Even a conflicting contribution must not fall through to automatic BM charge posting.
                    continue;
                }
                if (hasPaymentReference(connection, input.reference())) {
                    linkExisting(connection, id, input, accountantId);
                    continue;
                }
                Long chargeId = chargeFromDescription(input.description());
                if (chargeId != null) {
                    var ledger = AppRepository.lockChargeLedger(connection, chargeId);
                    // A closed charge stays pending; throwing here would roll back every other line in the file.
                    if (ledger != null && PeriodLock.isChargeOpen(connection, chargeId)
                            && input.amount().compareTo(ledger.balance()) <= 0
                            && !hasRelatedSubmission(connection, input, chargeId)) {
                        long payment = post(connection, input, accountantId, chargeId, ledger.balance());
                        link(connection, id, accountantId, payment, null);
                    }
                }
            }
            return inserted;
        });
    }

    // Older imports skipped confirmed transfers when the payer omitted the BM code.
    public static void repairConfirmedTransfers(Connection connection) throws SQLException {
        try (var query = connection.createStatement(); var rows = query.executeQuery(SELECT + """
                JOIN payments receipt ON receipt.reference_key = b.reference_key
                JOIN transfer_submissions s ON s.payment_id = receipt.id AND s.status = 'CONFIRMED'
                WHERE b.payment_id IS NULL AND b.contribution_id IS NULL
                """)) {
            while (rows.next()) {
                var row = read(rows);
                linkExisting(connection, row.id(), row.input(), null);
            }
        }
    }

    private static void linkExisting(Connection connection, long id, Input input, Long reviewer) throws SQLException {
        Long charge = chargeFromDescription(input.description());
        if (charge == null && CHARGE_REFERENCE.matcher(input.description()).find()) return;
        try (var update = connection.prepareStatement("""
                UPDATE bank_transactions b JOIN payments p ON p.reference_key = b.reference_key
                LEFT JOIN bank_transactions linked ON linked.payment_id = p.id
                LEFT JOIN transfer_submissions s ON s.payment_id = p.id
                LEFT JOIN billing_periods period ON period.period_year = YEAR(b.booked_on) AND period.period_month = MONTH(b.booked_on)
                SET b.payment_id = p.id, b.matched_by = COALESCE(?, b.imported_by), b.matched_at = CURRENT_TIMESTAMP
                WHERE b.id = ? AND b.payment_id IS NULL AND b.contribution_id IS NULL AND linked.id IS NULL
                  AND p.method = 'BANK_TRANSFER' AND p.amount = b.amount AND DATE(p.paid_at) = b.booked_on
                  AND BINARY UPPER(TRIM(p.reference)) = BINARY UPPER(TRIM(b.reference))
                  AND (? IS NULL OR p.charge_id = ?) AND COALESCE(period.closed, FALSE) = FALSE
                  AND (s.id IS NULL OR (s.charge_id = p.charge_id AND s.amount = b.amount AND s.transferred_on = b.booked_on
                       AND UPPER(TRIM(s.reference)) = b.reference_key))
                  AND NOT EXISTS (SELECT 1 FROM payment_corrections c WHERE c.payment_id = p.id AND c.kind = 'VOID')
                  AND NOT EXISTS (SELECT 1 FROM contributions c WHERE c.reference_key = b.reference_key)
                  AND NOT EXISTS (SELECT 1 FROM transfer_submissions t WHERE UPPER(t.active_reference) = b.reference_key
                                  AND (t.payment_id IS NULL OR t.payment_id <> p.id))
                """)) {
            update.setObject(1, reviewer);
            update.setLong(2, id);
            update.setObject(3, charge);
            update.setObject(4, charge);
            update.executeUpdate();
        }
    }

    public long matchContribution(long id, long accountantId) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            var row = lockStatement(connection, id);
            if (row.contributionId() != null) return row.contributionId();
            if (!row.pending()) throw new IllegalStateException("Giao dịch đã được ghép với phiếu thu.");
            var contribution = contribution(connection, row.input().reference());
            if (contribution == null || !contribution.matches(row.input())
                    || hasPaymentReference(connection, row.input().reference())) {
                throw new IllegalArgumentException("Không có đóng góp chuyển khoản khớp duy nhất theo mã, ngày và số tiền.");
            }
            link(connection, id, accountantId, null, contribution.id());
            return contribution.id();
        });
    }

    public long match(long id, long chargeId, BigDecimal expectedBalance, long accountantId) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            var suggestion = suggestions(connection).statements.get(id);
            if (suggestion != null) {
                if (suggestion.chargeId() != chargeId) throw new IllegalArgumentException("Báo chuyển khoản thuộc khoản thu khác.");
                return TransferRepository.confirm(connection, accountantId, suggestion.submissionId(), id, expectedBalance);
            }
            var row = lockStatement(connection, id);
            if (!row.pending()) {
                if (row.chargeId() != null && row.chargeId() == chargeId) return row.paymentId();
                throw new IllegalStateException("Giao dịch đã được đối chiếu với một khoản thu khác.");
            }
            if (contribution(connection, row.input().reference()) != null) {
                throw new IllegalArgumentException("Mã giao dịch đã được ghi nhận cho một đóng góp.");
            }
            if (hasPaymentReference(connection, row.input().reference())) {
                linkExisting(connection, id, row.input(), accountantId);
                var linked = byReference(connection, row.input().reference());
                if (linked.chargeId() == null || linked.chargeId() != chargeId) {
                    throw new IllegalArgumentException("Phiếu thu không khớp với giao dịch sao kê.");
                }
                return linked.paymentId();
            }
            AppRepository.lockChargeLedger(connection, chargeId);
            if (suggestions(connection).statements.containsKey(id) || hasRelatedSubmission(connection, row.input(), chargeId)) {
                throw new IllegalArgumentException("Hãy kiểm tra báo chuyển khoản của cư dân trước khi ghép.");
            }
            long payment = post(connection, row.input(), accountantId, chargeId, expectedBalance);
            link(connection, id, accountantId, payment, null);
            return payment;
        });
    }

    private static long post(Connection connection, Input input, long accountantId, long chargeId,
                             BigDecimal expectedBalance) throws SQLException {
        return AppRepository.postPayment(connection, chargeId, input.amount(), input.payer(), input.date(),
                PaymentMethod.BANK_TRANSFER, input.reference(), "Đối chiếu sao kê ngân hàng", accountantId,
                expectedBalance).id();
    }

    static void requireOutsideStatement(Connection connection, String reference) throws SQLException {
        if (byReference(connection, reference) != null) {
            throw new IllegalArgumentException("Giao dịch đã có trong sao kê. Hãy xử lý tại mục Sao kê ngân hàng.");
        }
    }

    static void requireCompatibleStatement(Connection connection, String reference, Contribution contribution) throws SQLException {
        var row = byReference(connection, reference);
        if (row != null && (!row.pending() || !row.input().date().equals(contribution.receivedOn())
                || row.input().amount().compareTo(contribution.amount()) != 0)) {
            throw new IllegalArgumentException("Mã giao dịch đã đối chiếu hoặc khác ngày, số tiền trên sao kê.");
        }
    }

    private static BankTransaction lockStatement(Connection connection, long id) throws SQLException {
        // Import and transfer review take the reference lock before touching the statement row.
        try (var query = connection.prepareStatement("SELECT reference FROM bank_transactions WHERE id = ?")) {
            query.setLong(1, id);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Không tìm thấy giao dịch trong sao kê.");
                AppRepository.lockReference(connection, result.getString(1));
            }
        }
        try (var query = connection.prepareStatement(SELECT + " WHERE b.id = ? FOR UPDATE OF b")) {
            query.setLong(1, id);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Không tìm thấy giao dịch trong sao kê.");
                var row = read(result);
                if (row.pending()) PeriodLock.requireOpen(connection, row.input().date());
                return row;
            }
        }
    }

    private static BankTransaction byReference(Connection connection, String reference) throws SQLException {
        try (var query = connection.prepareStatement(SELECT + " WHERE b.reference_key = UPPER(?)")) {
            query.setString(1, reference);
            try (var result = query.executeQuery()) {
                return result.next() ? read(result) : null;
            }
        }
    }

    private static BankTransaction read(ResultSet result) throws SQLException {
        return read(result, null);
    }

    private static BankTransaction read(ResultSet result, TransferMatch transfer) throws SQLException {
        var input = new Input(result.getString("reference").strip(), result.getObject("booked_on", LocalDate.class),
                result.getBigDecimal("amount"), result.getString("payer_name"), result.getString("description"));
        return new BankTransaction(result.getLong("id"), input, result.getObject("payment_id", Long.class),
                result.getObject("charge_id", Long.class), result.getObject("contribution_id", Long.class), transfer);
    }

    private static long insert(Connection connection, Input input, long accountantId) throws SQLException {
        try (var insert = connection.prepareStatement("""
                INSERT INTO bank_transactions(reference, booked_on, amount, payer_name, description, imported_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            insert.setString(1, input.reference());
            insert.setObject(2, input.date());
            insert.setBigDecimal(3, input.amount());
            insert.setString(4, input.payer());
            insert.setString(5, input.description());
            insert.setLong(6, accountantId);
            insert.executeUpdate();
            try (var result = insert.getGeneratedKeys()) {
                if (!result.next()) throw new SQLException("Không lưu được giao dịch sao kê.");
                return result.getLong(1);
            }
        }
    }

    private record TransferredContribution(long id, String reference, LocalDate date, BigDecimal amount) {
        boolean matches(Input input) {
            return reference.strip().equalsIgnoreCase(input.reference()) && date.equals(input.date())
                    && amount.compareTo(input.amount()) == 0;
        }
    }

    private static TransferredContribution contribution(Connection connection, String reference) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, reference, received_on, amount FROM contributions
                WHERE reference_key = UPPER(?) AND method = 'BANK_TRANSFER' FOR SHARE
                """)) {
            query.setString(1, reference);
            try (var result = query.executeQuery()) {
                return result.next() ? new TransferredContribution(result.getLong("id"), result.getString("reference"),
                        result.getObject("received_on", LocalDate.class), result.getBigDecimal("amount")) : null;
            }
        }
    }

    private static boolean hasPaymentReference(Connection connection, String reference) throws SQLException {
        try (var query = connection.prepareStatement("SELECT 1 FROM payments WHERE reference_key = UPPER(?)")) {
            query.setString(1, reference);
            try (var result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean hasRelatedSubmission(Connection connection, Input input, long chargeId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT 1 FROM transfer_submissions s
                WHERE UPPER(s.active_reference) = UPPER(?) OR (s.charge_id = ? AND s.amount = ?
                    AND (s.status = 'PENDING' OR (s.status = 'CONFIRMED' AND ABS(DATEDIFF(s.transferred_on, ?)) <= 3
                        AND NOT EXISTS (SELECT 1 FROM bank_transactions b WHERE b.payment_id = s.payment_id))))
                LIMIT 1
                """)) {
            query.setString(1, input.reference());
            query.setLong(2, chargeId);
            query.setBigDecimal(3, input.amount());
            query.setObject(4, input.date());
            try (var result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    static final class Suggestions {
        // A null value marks a conflict. Neither side may be posted independently in that case.
        final HashMap<Long, TransferMatch> statements = new HashMap<>();
        final HashMap<Long, TransferMatch> reports = new HashMap<>();

        TransferMatch report(long id) {
            if (reports.containsKey(id) && reports.get(id) == null) {
                throw new IllegalArgumentException("Sao kê chưa khớp duy nhất với báo chuyển khoản. Hãy kiểm tra lại.");
            }
            return reports.get(id);
        }
    }

    static Suggestions suggestions(Connection connection) throws SQLException {
        var matches = new Suggestions();
        // Resolve over the entire pending set before pagination. Exact codes take precedence over BM hints.
        try (var query = connection.createStatement(); var rows = query.executeQuery("""
                SELECT b.id, b.reference, b.description, s.id AS submission, s.reference AS reported, s.charge_id,
                       s.payment_id, UPPER(s.active_reference) = b.reference_key AS same_code,
                       s.amount = b.amount
                         AND p.id IS NULL AND c.id IS NULL AND rc.id IS NULL
                         AND ((s.status = 'PENDING' AND s.transferred_on = b.booked_on AND rp.id IS NULL) OR
                              (s.status = 'CONFIRMED' AND rp.id = s.payment_id AND rp.method = 'BANK_TRANSFER'
                               AND rp.charge_id = s.charge_id AND rp.amount = b.amount
                               AND ABS(DATEDIFF(s.transferred_on, b.booked_on)) <= 3
                               AND ABS(DATEDIFF(DATE(rp.paid_at), b.booked_on)) <= 3
                               AND NOT EXISTS (SELECT 1 FROM payment_corrections pc WHERE pc.payment_id = rp.id AND pc.kind = 'VOID')))
                         AS compatible
                FROM transfer_submissions s JOIN bank_transactions b
                  ON UPPER(s.active_reference) = b.reference_key OR (s.amount = b.amount
                      AND LOCATE(CONCAT('BM', s.charge_id), UPPER(b.description)) > 0
                      AND NOT EXISTS (SELECT 1 FROM bank_transactions x WHERE x.reference_key = UPPER(s.reference))
                      AND NOT EXISTS (SELECT 1 FROM transfer_submissions t WHERE UPPER(t.active_reference) = b.reference_key))
                LEFT JOIN payments p ON p.reference_key = b.reference_key
                LEFT JOIN contributions c ON c.reference_key = b.reference_key
                LEFT JOIN payments rp ON rp.reference_key = UPPER(s.reference)
                LEFT JOIN contributions rc ON rc.reference_key = UPPER(s.reference)
                WHERE b.payment_id IS NULL AND b.contribution_id IS NULL
                  AND (s.status = 'PENDING' OR (s.status = 'CONFIRMED' AND ABS(DATEDIFF(s.transferred_on, b.booked_on)) <= 3
                       AND NOT EXISTS (SELECT 1 FROM bank_transactions linked WHERE linked.payment_id = s.payment_id)))
                """)) {
            while (rows.next()) {
                String description = rows.getString("description");
                Long bm = chargeFromDescription(description);
                long charge = rows.getLong("charge_id");
                boolean sameCode = rows.getBoolean("same_code");
                boolean sameCharge = bm != null && bm == charge;
                if (!sameCode && !sameCharge) continue;
                long id = rows.getLong("id"), submission = rows.getLong("submission");
                String reference = rows.getString("reference"), reported = rows.getString("reported");
                TransferMatch candidate = rows.getBoolean("compatible")
                        && (!sameCode || reference.equalsIgnoreCase(reported))
                        && (sameCharge || !CHARGE_REFERENCE.matcher(description).find())
                        ? new TransferMatch(id, reference, submission, reported, charge, rows.getObject("payment_id", Long.class)) : null;
                matches.statements.put(id, matches.statements.containsKey(id) ? null : candidate);
                matches.reports.put(submission, matches.reports.containsKey(submission) ? null : candidate);
            }
        }
        matches.statements.replaceAll((id, m) -> m != null && matches.reports.get(m.submissionId()) == m ? m : null);
        matches.reports.replaceAll((id, m) -> m != null && matches.statements.get(m.transactionId()) == m ? m : null);
        return matches;
    }

    private static void link(Connection connection, long id, long accountantId, Long paymentId, Long contributionId)
            throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE bank_transactions SET payment_id = ?, contribution_id = ?, matched_by = ?, matched_at = CURRENT_TIMESTAMP
                WHERE id = ? AND payment_id IS NULL AND contribution_id IS NULL
                """)) {
            update.setObject(1, paymentId);
            update.setObject(2, contributionId);
            update.setLong(3, accountantId);
            update.setLong(4, id);
            if (update.executeUpdate() != 1) throw new SQLException("Trạng thái giao dịch sao kê đã thay đổi.");
        }
    }

    static long confirmTransfer(Connection connection, TransferMatch match, long reviewer, BigDecimal balance) throws SQLException {
        var row = lockStatement(connection, match.transactionId());
        if (!row.pending() || !match.equals(suggestions(connection).report(match.submissionId()))) {
            throw new IllegalArgumentException("Sao kê đã thay đổi. Hãy kiểm tra lại.");
        }
        long payment = match.paymentId() != null ? match.paymentId()
                : post(connection, row.input(), reviewer, match.chargeId(), balance);
        link(connection, row.id(), reviewer, payment, null);
        return payment;
    }

    private static Long chargeFromDescription(String description) {
        var tokens = CHARGE_REFERENCE.matcher(description);
        if (!tokens.find()) return null;
        String id = tokens.group(1);
        if (tokens.find()) return null;
        try {
            return Long.valueOf(id);
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
