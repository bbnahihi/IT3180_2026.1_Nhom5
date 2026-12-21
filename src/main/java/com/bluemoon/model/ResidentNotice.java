package com.bluemoon.model;

import com.bluemoon.model.Domain.CalculationBasis;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public record ResidentNotice(long periodId, String period, String apartmentCode, Kind kind, BigDecimal amount,
                             LocalDate dueOn, Instant sentAt, String sender, Long paymentId, String body) {
    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    public static final String TRANSFER_GUIDANCE =
            "Chuyển riêng từng khoản còn nợ. Nội dung chuyển khoản chỉ ghi mã BM của khoản đó. "
            + "Nếu đã chuyển gộp, gửi mã giao dịch cho kế toán để đối soát thủ công.";

    public sealed interface Popup permits Emergency, PaymentAlert {}

    public record Emergency(long id, String message, String sender, Instant sentAt) implements Popup {}

    public static String feeLine(String name, CalculationBasis basis, BigDecimal quantity, BigDecimal price,
                                 LocalDate moveIn, BigDecimal billed) {
        return feeLine(name, basis, quantity, price, moveIn, billed, BigDecimal.ZERO);
    }

    public static String feeLine(String name, CalculationBasis basis, BigDecimal quantity, BigDecimal price,
                                 LocalDate moveIn, BigDecimal billed, BigDecimal paid) {
        return feeLine(name, basis, quantity, price, moveIn, billed, paid, null);
    }

    public static String feeLine(String name, CalculationBasis basis, BigDecimal quantity, BigDecimal price,
                                 LocalDate moveIn, BigDecimal billed, BigDecimal paid, Domain.VehicleDays vehicleDays) {
        var number = NumberFormat.getNumberInstance(VI);
        String count = number.format(quantity);
        String unit = switch (basis) {
            case PER_M2 -> count + " m² × ";
            case PER_RESIDENT -> count + " người × ";
            case PER_MOTORCYCLE -> count + " xe máy × ";
            case PER_CAR -> count + " ô tô × ";
            case FIXED -> "Mức cố định ";
            case EXTERNAL_BILL -> "Theo hóa đơn nhà cung cấp ";
            case VOLUNTARY -> "Đóng góp tự nguyện ";
        };
        String days = basis == CalculationBasis.PER_M2 && moveIn != null ? " × %d/%d ngày".formatted(
                moveIn.lengthOfMonth() - moveIn.getDayOfMonth() + 1, moveIn.lengthOfMonth()) : "";
        String formula = vehicleDays == null ? unit + number.format(price) + days
                : vehicleDays.formula(basis, number.format(price));
        String line = name + " · " + formula + " = " + number.format(billed) + " VND";
        if (paid.signum() == 0) return line;
        return line + " · Đã thanh toán " + number.format(paid) + " VND · Còn " + number.format(billed.subtract(paid)) + " VND";
    }

    public static String feeMessage(String code, String period, BigDecimal total, LocalDate due, String lines) {
        return """
                Thông báo thu phí BlueMoon

                Căn hộ %s · Kỳ thu %s
                %s

                %s %s VND
                Hạn nộp %s
                Mở Phí & công nợ trong BlueMoon để xem số dư hiện tại.
                """.formatted(code, period, lines == null ? "Thông báo cũ chưa lưu chi tiết từng khoản."
                        : lines + "\n" + TRANSFER_GUIDANCE,
                lines == null ? "Tổng tiền lúc phát hành" : "Còn phải nộp lúc gửi",
                NumberFormat.getIntegerInstance(VI).format(total), due.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
    }

    public enum Kind { FEE_NOTICE, DEBT_REMINDER, PAYMENT_RECEIVED }

    public record PaymentAlert(long paymentId, BigDecimal amount, String period, String fee) implements Popup {
        public String message() {
            return NumberFormat.getIntegerInstance(VI).format(amount) + " đ · " + fee + " · Kỳ " + period
                    + "\nBiên lai PT-" + paymentId;
        }
    }

    public record Target(long apartmentId, String apartmentCode, String householdName, BigDecimal amount) {}

    public record Schedule(boolean enabled, int intervalDays, LocalDate lastRun) {}

    public enum EmailStatus { QUEUED, SENDING, ACCEPTED, FAILED, UNKNOWN, SIMULATED }

    public record EmailQueueResult(int inApp, int queued, int missingContact) {}

    public record EmailDelivery(long id, String address, String apartmentCode, String period,
                                BigDecimal amount, LocalDate dueOn, String body) {}

    public record EmailAttempt(String apartmentCode, String period, String address, EmailStatus status,
                               Instant queuedAt, Instant finishedAt, String sender, String body) {}
}
