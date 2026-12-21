package com.bluemoon.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class Domain {
    private Domain() {}

    public static final java.time.ZoneId VIETNAM = java.time.ZoneId.of("Asia/Ho_Chi_Minh");

    public enum Role { ADMIN, ACCOUNTANT, RESIDENT }
    public enum CalculationBasis {
        PER_M2, PER_RESIDENT, PER_MOTORCYCLE, PER_CAR, FIXED, EXTERNAL_BILL, VOLUNTARY;

        public boolean isParking() { return this == PER_MOTORCYCLE || this == PER_CAR; }
    }

    public record VehicleDays(int total, int monthDays) {
        public VehicleDays {
            if (total < 0 || monthDays < 28 || monthDays > 31) throw new IllegalArgumentException("Số ngày gửi xe không hợp lệ.");
        }

        public String formula(CalculationBasis basis, String price) {
            String type = switch (basis) {
                case PER_MOTORCYCLE -> "xe máy";
                case PER_CAR -> "ô tô";
                default -> throw new IllegalArgumentException("Chỉ áp dụng cho phí gửi xe.");
            };
            return total + " ngày gửi " + type + " × " + price + " / " + monthDays + " ngày";
        }
    }
    public enum VehicleType { MOTORCYCLE, CAR }
    public enum UtilityType { ELECTRICITY, WATER, INTERNET }
    public enum RequestCategory { MAINTENANCE, CLEANING, SECURITY, NOISE, OTHER }
    public enum RequestStatus { RECEIVED, IN_PROGRESS, RESOLVED }
    public enum OccupancyStatus { OCCUPIED, VACANT, RENTED }
    public enum ResidenceStatus { PERMANENT_RESIDENCE, TEMPORARY_RESIDENCE, TEMPORARY_ABSENCE }
    public enum Gender { MALE, FEMALE }
    public enum HouseholdRelationship { HEAD, WIFE, HUSBAND, CHILD, PARENT, TENANT, OTHER }
    public enum PaymentMethod { CASH, BANK_TRANSFER }
    public enum ChargeStatus { NO_CHARGE, UNPAID, PARTIALLY_PAID, PAID }

    public record AppUser(long id, String username, String displayName, Role role, Long apartmentId,
                          String email, String phone, AccountSession session) {
        public AppUser(long id, String username, String displayName, Role role) {
            this(id, username, displayName, role, null, null, null, null);
        }

        public AppUser(long id, String username, String displayName, Role role, Long apartmentId) {
            this(id, username, displayName, role, apartmentId, null, null, null);
        }
    }

    public record AccountSession(long version, SessionValidator validator) {}

    @FunctionalInterface
    public interface SessionValidator {
        boolean isCurrent(AppUser user) throws java.sql.SQLException;
    }

    public record PasswordResetEvent(LocalDateTime resetAt, String administrator) {}

    public record UserAccount(long id, String username, String displayName, Role role,
                              boolean active, boolean loginLocked, String email, String phone,
                              boolean recoveryVerified, Long apartmentId) {
        public UserAccount(long id, String username, String displayName, Role role, boolean active,
                           boolean loginLocked, String email, String phone, boolean recoveryVerified) {
            this(id, username, displayName, role, active, loginLocked, email, phone, recoveryVerified, null);
        }

        public UserAccount(long id, String username, String displayName, Role role,
                           boolean active, boolean loginLocked, String email, String phone) {
            this(id, username, displayName, role, active, loginLocked, email, phone, false);
        }

        public UserAccount(long id, String username, String displayName, Role role,
                           boolean active, boolean loginLocked) {
            this(id, username, displayName, role, active, loginLocked, null, null);
        }
    }

    public record LoginCredential(AppUser user, String passwordHash, boolean loginLocked) {}

    public record Apartment(Long id, String code, String householdCode, BigDecimal areaM2,
                            String householdName, String contactPhone, LocalDate moveInDate,
                            OccupancyStatus occupancyStatus, boolean active, LocalDate householdMoveInDate,
                            String location) {
        public Apartment(Long id, String code, String householdCode, BigDecimal areaM2, String householdName,
                         String contactPhone, LocalDate moveInDate, OccupancyStatus occupancyStatus, boolean active,
                         LocalDate householdMoveInDate) {
            this(id, code, householdCode, areaM2, householdName, contactPhone, moveInDate, occupancyStatus, active,
                    householdMoveInDate, null);
        }

        public Apartment(Long id, String code, String householdCode, BigDecimal areaM2, String householdName,
                         String contactPhone, LocalDate moveInDate, OccupancyStatus occupancyStatus, boolean active) {
            this(id, code, householdCode, areaM2, householdName, contactPhone, moveInDate, occupancyStatus, active, null);
        }

        public int floor() {
            if (code == null || !code.matches("[A-Z][0-9]{3,4}")) return 0;
            String digits = code.substring(1);
            return Integer.parseInt(digits.substring(0, digits.length() - 2));
        }
    }

    public record Resident(Long id, long apartmentId, String fullName, LocalDate dateOfBirth,
                           Gender gender, String nationalId, HouseholdRelationship relationship,
                           LocalDate moveInDate, LocalDate moveOutDate) {
        public Resident(Long id, long apartmentId, String fullName, LocalDate dateOfBirth,
                        Gender gender, String nationalId, HouseholdRelationship relationship, LocalDate moveInDate) {
            this(id, apartmentId, fullName, dateOfBirth, gender, nationalId, relationship, moveInDate, null);
        }
    }

    public record ResidentDirectoryEntry(Apartment apartment, Resident resident, ResidenceStatus residenceStatus) {}

    public record ResidenceChange(long id, long residentId, String residentName, String apartmentCode,
                                  ResidenceStatus status, LocalDate startDate, LocalDate endDate,
                                  String reason, LocalDateTime recordedAt, String recordedBy) {}

    public record Vehicle(long id, long apartmentId, String apartmentCode, String householdName,
                          VehicleType type, String licensePlate, boolean active, LocalDate registeredFrom,
                          LocalDate stoppedOn) {}

    public record UtilityBill(long id, int year, int month, long apartmentId, String apartmentCode,
                              UtilityType type, BigDecimal amount, String provider, String reference,
                              boolean issued) {}

    public record UtilityBillInput(Long id, int year, int month, long apartmentId, UtilityType type,
                                   BigDecimal amount, String provider, String reference) {}

    public record ResidentRequest(long id, long apartmentId, String apartmentCode, String reporterName,
                                  RequestCategory category, String subject, String description,
                                  RequestStatus status, String handlingNote,
                                  LocalDateTime createdAt, LocalDateTime updatedAt, String createdByUsername,
                                  long revision) {}

    public record ResidentRequestInput(Long id, long apartmentId, String reporterName,
                                      RequestCategory category, String subject, String description,
                                      RequestStatus status, String handlingNote, long revision) {}

    public record FeeType(long id, String code, String name, boolean required,
                          CalculationBasis basis, BigDecimal unitPrice,
                          LocalDate effectiveFrom, boolean active) {}

    public record BillingPreview(int chargeCount, BigDecimal totalAmount, java.util.List<String> apartments,
                                 String token) {}

    public record BillingPeriod(long id, int year, int month, LocalDate issueDate,
                                LocalDate dueDate, int chargeCount, BigDecimal totalAmount, boolean closed) {
        public BillingPeriod(long id, int year, int month, LocalDate issueDate,
                             LocalDate dueDate, int chargeCount, BigDecimal totalAmount) {
            this(id, year, month, issueDate, dueDate, chargeCount, totalAmount, false);
        }

        public String label() {
            return "%02d/%d".formatted(month, year);
        }
    }

    public record ChargeSummary(long id, long periodId, long apartmentId, String apartmentCode, String householdName,
                                String feeName, String period, CalculationBasis basis,
                                BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount,
                                BigDecimal paid, BigDecimal balance, ChargeStatus status,
                                LocalDate dueDate, LocalDate prorationDate, VehicleDays vehicleDays) {
        public ChargeSummary(long id, long periodId, long apartmentId, String apartmentCode, String householdName,
                             String feeName, String period, CalculationBasis basis, BigDecimal quantity,
                             BigDecimal unitPrice, BigDecimal amount, BigDecimal paid, BigDecimal balance,
                             ChargeStatus status, LocalDate dueDate, LocalDate prorationDate) {
            this(id, periodId, apartmentId, apartmentCode, householdName, feeName, period, basis, quantity,
                    unitPrice, amount, paid, balance, status, dueDate, prorationDate, null);
        }
    }

    public record PaymentRecord(long id, String apartmentCode, String householdName,
                                String feeName, String period, LocalDateTime paidAt,
                                String payerName, BigDecimal amount, BigDecimal appliedAmount,
                                PaymentMethod method, String reference,
                                String note, String recordedBy) {}

    public record PaymentReceipt(BigDecimal received, BigDecimal applied, BigDecimal credit) {}

    public record PaymentApplication(long receiptId, String reference, PaymentMethod method, LocalDateTime appliedAt,
                                     BigDecimal appliedAmount, boolean fromCredit) {}

    public record ContributionRecord(long id, String apartmentCode, String householdName,
                                    String feeName, LocalDate receivedOn, BigDecimal amount,
                                    PaymentMethod method, String reference, String note,
                                    String recordedBy) {}

    public record Contribution(long feeTypeId, long apartmentId, BigDecimal amount,
                               LocalDate receivedOn, PaymentMethod method, String reference, String note) {}

    public record ContributionFund(long feeTypeId, String code, String name, boolean active,
                                   LocalDate startDate, LocalDate endDate) {
        public boolean legacy() {
            return startDate == null;
        }
    }

    public record HouseholdDebt(String apartmentCode, String householdName, int floor, BigDecimal areaM2,
                                int residentCount, BigDecimal totalDue, BigDecimal paid, BigDecimal balance,
                                BigDecimal creditBalance,
                                ChargeStatus status, LocalDateTime lastPaidAt, String period, LocalDate dueDate) {
        public boolean isOverdue(LocalDate date, int months) {
            return balance.signum() > 0 && dueDate.plusMonths(months).isBefore(date);
        }
    }

    public record DashboardSummary(String period, BigDecimal totalAmount, BigDecimal paidAmount,
                                   BigDecimal balance, int apartmentCount, int paidCharges,
                                   int openCharges) {}
}
