package com.bluemoon.service;

import com.bluemoon.model.Domain.CalculationBasis;
import com.bluemoon.model.Domain.ChargeStatus;
import com.bluemoon.model.Domain.VehicleDays;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public final class BillingRules {
    private BillingRules() {}

    public static LocalDate rateDate(int year, int month) {
        return LocalDate.of(year, month, 1);
    }

    public static BigDecimal calculate(CalculationBasis basis, BigDecimal areaM2, BigDecimal unitPrice) {
        return calculate(basis, areaM2, unitPrice, 0);
    }

    public static BigDecimal calculate(CalculationBasis basis, BigDecimal areaM2,
                                       BigDecimal unitPrice, int residentCount) {
        return calculate(basis, areaM2, unitPrice, residentCount, 0, 0);
    }

    public static LocalDate serviceProrationDate(String feeCode, CalculationBasis basis, LocalDate firstDay,
                                                 LocalDate householdMoveIn) {
        return ("SERVICE".equalsIgnoreCase(feeCode) || "MANAGEMENT".equalsIgnoreCase(feeCode))
                && basis == CalculationBasis.PER_M2 && householdMoveIn != null
                && householdMoveIn.isAfter(firstDay) && householdMoveIn.isBefore(firstDay.plusMonths(1))
                ? householdMoveIn : null;
    }

    public static BigDecimal calculate(CalculationBasis basis, BigDecimal areaM2, BigDecimal unitPrice,
                                       int residentCount, int motorcycleCount, int carCount) {
        return calculate(basis, areaM2, unitPrice, residentCount, motorcycleCount, carCount, null);
    }

    public static BigDecimal calculate(CalculationBasis basis, BigDecimal areaM2, BigDecimal unitPrice,
                                       int residentCount, int motorcycleCount, int carCount, LocalDate prorationDate) {
        if (basis != null && basis.isParking()) {
            throw new IllegalArgumentException("Phí gửi xe cần số ngày đăng ký trong tháng thu.");
        }
        if (basis == null || basis == CalculationBasis.VOLUNTARY || areaM2 == null
                || areaM2.signum() <= 0 || unitPrice == null || unitPrice.signum() < 0
                || residentCount < 0 || motorcycleCount < 0 || carCount < 0) {
            throw new IllegalArgumentException("Diện tích phải lớn hơn 0 và đơn giá không được âm.");
        }
        BigDecimal amount = quantity(basis, areaM2, residentCount, motorcycleCount, carCount).multiply(unitPrice);
        if (prorationDate == null) return checkedCharge(amount.setScale(0, RoundingMode.HALF_UP));
        int monthDays = prorationDate.lengthOfMonth();
        return prorate(amount, monthDays - prorationDate.getDayOfMonth() + 1, monthDays);
    }

    public static BigDecimal parkingFee(BigDecimal monthlyRate, VehicleDays days) {
        if (monthlyRate == null || monthlyRate.signum() < 0 || days == null) {
            throw new IllegalArgumentException("Kiểm tra đơn giá tháng và số ngày gửi xe.");
        }
        return prorate(monthlyRate, days.total(), days.monthDays());
    }

    private static BigDecimal prorate(BigDecimal monthly, int days, int monthDays) {
        return checkedCharge(monthly.multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(monthDays), 0, RoundingMode.HALF_UP));
    }

    private static BigDecimal checkedCharge(BigDecimal amount) {
        if (amount.precision() > 15) {
            throw new IllegalArgumentException("Khoản phải thu vượt 999.999.999.999.999 đồng. Kiểm tra số lượng và đơn giá.");
        }
        return amount;
    }

    public static BigDecimal quantity(CalculationBasis basis, BigDecimal areaM2, int residentCount,
                                      int motorcycleCount, int carCount) {
        return switch (basis) {
            case PER_M2 -> areaM2;
            case PER_RESIDENT -> BigDecimal.valueOf(residentCount);
            case PER_MOTORCYCLE -> BigDecimal.valueOf(motorcycleCount);
            case PER_CAR -> BigDecimal.valueOf(carCount);
            case FIXED, EXTERNAL_BILL -> BigDecimal.ONE;
            case VOLUNTARY -> throw new IllegalArgumentException("Khoản đóng góp không được tính tự động.");
        };
    }

    public static ChargeStatus status(BigDecimal amount, BigDecimal paid) {
        if (amount == null || amount.signum() < 0 || paid == null || paid.signum() < 0 || paid.compareTo(amount) > 0) {
            throw new IllegalArgumentException("Dữ liệu khoản phải thu không hợp lệ.");
        }
        if (amount.signum() == 0) return ChargeStatus.NO_CHARGE;
        if (paid.signum() == 0) return ChargeStatus.UNPAID;
        return paid.compareTo(amount) == 0 ? ChargeStatus.PAID : ChargeStatus.PARTIALLY_PAID;
    }

    public static void validatePayment(BigDecimal amount, BigDecimal balance) {
        validatePaymentAmount(amount);
        if (balance == null || balance.signum() <= 0) {
            throw new IllegalArgumentException("Khoản phải thu không còn số dư cần thanh toán.");
        }
    }

    static void validatePaymentAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Số tiền thu phải lớn hơn 0.");
        }
        if (amount.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Số tiền thu phải là số nguyên VND.");
        }
        if (amount.compareTo(new BigDecimal("999999999999999")) > 0) {
            throw new IllegalArgumentException("Số tiền thu vượt quá giới hạn cho phép.");
        }
    }
}
