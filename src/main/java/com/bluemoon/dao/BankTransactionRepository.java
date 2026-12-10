package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.BankTransaction;
import com.bluemoon.model.BankTransaction.Input;
import com.bluemoon.model.BankVariance;
import com.bluemoon.model.Domain.Contribution;
import com.bluemoon.model.Domain.PaymentMethod;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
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
            while (result.next()) rows.add(read(result));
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
                do {
                    if (result.getObject("id") != null) rows.add(read(result));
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
            query.setTimestamp(1, Timestamp.valueOf(start.atStartOfDay()));
            query.setTimestamp(2, Timestamp.valueOf(end.atStartOfDay()));
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    var item = varianceItem(result, BankVariance.Source.RECEIPT,
                            result.getTimestamp("paid_at").toLocalDateTime().toLocalDate(), null, null);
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
                SELECT id, reference, booked_on, amount, payment_id, contribution_id FROM bank_transactions
                WHERE booked_on >= ? AND booked_on < ?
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
                    if (receipt != null && item.date().equals(receipt.date())
                            && item.amount().compareTo(receipt.amount()) == 0 && receipt.reference() != null
                            && item.reference().strip().equalsIgnoreCase(receipt.reference().strip())) {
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
                Long chargeId = chargeFromDescription(input.description());
                if (chargeId != null) {
                    Long payment = matchingPayment(connection, input, chargeId);
                    if (payment == null && !hasPaymentReference(connection, input.reference())
                            && !hasConflictingSubmission(connection, input, chargeId)) {
                        var ledger = AppRepository.lockChargeLedger(connection, chargeId);
                        if (ledger != null && input.amount().compareTo(ledger.balance()) <= 0) {
                            payment = post(connection, input, accountantId, chargeId, ledger.balance());
                        }
                    }
                    if (payment != null) finish(connection, id, input, accountantId, chargeId, payment);
                }
            }
            return inserted;
        });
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
            var row = lockStatement(connection, id);
            if (!row.pending()) {
                if (row.chargeId() != null && row.chargeId() == chargeId) return row.paymentId();
                throw new IllegalStateException("Giao dịch đã được đối chiếu với một khoản thu khác.");
            }
            if (contribution(connection, row.input().reference()) != null) {
                throw new IllegalArgumentException("Mã giao dịch đã được ghi nhận cho một đóng góp.");
            }
            Long payment = matchingPayment(connection, row.input(), chargeId);
            if (payment == null) payment = post(connection, row.input(), accountantId, chargeId, expectedBalance);
            finish(connection, id, row.input(), accountantId, chargeId, payment);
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
        try (var query = connection.prepareStatement(SELECT + " WHERE b.id = ? FOR UPDATE OF b")) {
            query.setLong(1, id);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Không tìm thấy giao dịch trong sao kê.");
                var row = read(result);
                if (row.pending()) {
                    AppRepository.lockReference(connection, row.input().reference());
                    PeriodLock.requireOpen(connection, row.input().date());
                }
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
        var input = new Input(result.getString("reference").strip(), result.getObject("booked_on", LocalDate.class),
                result.getBigDecimal("amount"), result.getString("payer_name"), result.getString("description"));
        return new BankTransaction(result.getLong("id"), input, result.getObject("payment_id", Long.class),
                result.getObject("charge_id", Long.class), result.getObject("contribution_id", Long.class));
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

    private static Long matchingPayment(Connection connection, Input input, long chargeId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, charge_id, DATE(paid_at) AS paid_on, amount, method, reference
                FROM payments p WHERE reference_key = UPPER(?)
                  AND NOT EXISTS (SELECT 1 FROM payment_corrections c WHERE c.payment_id = p.id AND c.kind = 'VOID')
                """)) {
            query.setString(1, input.reference());
            try (var result = query.executeQuery()) {
                if (!result.next() || result.getLong("charge_id") != chargeId
                        || !input.reference().equalsIgnoreCase(result.getString("reference").strip())
                        || !input.date().equals(result.getObject("paid_on", LocalDate.class))
                        || input.amount().compareTo(result.getBigDecimal("amount")) != 0
                        || !PaymentMethod.BANK_TRANSFER.name().equals(result.getString("method"))) return null;
                long payment = result.getLong("id");
                return result.next() ? null : payment;
            }
        }
    }

    private static boolean hasConflictingSubmission(Connection connection, Input input, long chargeId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT 1 FROM transfer_submissions
                WHERE active_reference = ? AND (charge_id <> ? OR amount <> ? OR transferred_on <> ?)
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

    private static void finish(Connection connection, long id, Input input, long accountantId, long chargeId,
                               long paymentId) throws SQLException {
        link(connection, id, accountantId, paymentId, null);
        try (var update = connection.prepareStatement("""
                UPDATE transfer_submissions s
                LEFT JOIN transfer_submissions existing ON existing.payment_id = ?
                SET s.payment_id = ?, s.reviewed_by = ?, s.reviewed_at = CURRENT_TIMESTAMP, s.status = 'CONFIRMED'
                WHERE s.status = 'PENDING' AND s.charge_id = ? AND s.reference = ? AND s.amount = ? AND s.transferred_on = ?
                  AND existing.id IS NULL
                """)) {
            update.setLong(1, paymentId);
            update.setLong(2, paymentId);
            update.setLong(3, accountantId);
            update.setLong(4, chargeId);
            update.setString(5, input.reference());
            update.setBigDecimal(6, input.amount());
            update.setObject(7, input.date());
            update.executeUpdate();
        }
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
