package com.bluemoon.service;

import com.bluemoon.dao.ResidentNoticeRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.ResidentNotice;
import com.bluemoon.model.ResidentNotice.EmailAttempt;
import com.bluemoon.model.ResidentNotice.Emergency;
import com.bluemoon.model.ResidentNotice.EmailQueueResult;
import com.bluemoon.model.ResidentNotice.Kind;
import com.bluemoon.model.ResidentNotice.Schedule;
import com.bluemoon.model.ResidentNotice.Target;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

public final class ResidentNoticeService {
    private final ResidentNoticeRepository repository;
    private final Clock clock;

    public ResidentNoticeService(ResidentNoticeRepository repository) {
        this(repository, Clock.system(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    public ResidentNoticeService(ResidentNoticeRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public List<ResidentNotice> list(AppUser user) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() != Role.RESIDENT) return repository.list(null);
        return user.apartmentId() == null ? List.of() : repository.list(user.apartmentId());
    }

    public int sendEmergency(AppUser user, String message) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        if (message == null || message.isBlank() || message.strip().length() > 1000) {
            throw new IllegalArgumentException("Nhập nội dung cảnh báo từ 1 đến 1.000 ký tự.");
        }
        return repository.sendEmergency(user.id(), message.strip());
    }

    public List<Emergency> emergencies(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.RESIDENT);
        return repository.emergencies(user.role() == Role.RESIDENT ? user.id() : null, false);
    }

    public ResidentNotice.Popup nextPopup(AppUser user) throws SQLException {
        var emergencies = pendingEmergencies(user);
        return emergencies.isEmpty() ? pendingPayment(user) : emergencies.getFirst();
    }

    public ResidentNotice.PaymentAlert pendingPayment(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        return user.apartmentId() == null ? null : repository.pendingPayment(user.id(), user.apartmentId());
    }

    public void acknowledgePayment(AppUser user, long paymentId) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        if (paymentId <= 0) throw new IllegalArgumentException("Chọn phiếu thu hợp lệ.");
        repository.acknowledgePayment(user.id(), paymentId);
    }

    public List<Emergency> pendingEmergencies(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        return repository.emergencies(user.id(), true);
    }

    public void acknowledgeEmergency(AppUser user, long noticeId) throws SQLException {
        AccessRules.requireRole(user, Role.RESIDENT);
        repository.acknowledgeEmergency(user.id(), noticeId);
    }

    public List<Target> targets(AppUser user, long periodId, Kind kind) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        validate(periodId, kind);
        return repository.targets(periodId, kind, LocalDate.now(clock));
    }

    public int send(AppUser user, long periodId, Set<Long> apartmentIds, Kind kind) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        validate(periodId, kind);
        return repository.send(periodId, selectedApartments(apartmentIds), kind, LocalDate.now(clock), user.id());
    }

    public EmailQueueResult queueFeeEmails(AppUser user, long periodId, Set<Long> apartmentIds) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        validate(periodId, Kind.FEE_NOTICE);
        return repository.queueFeeEmails(periodId, selectedApartments(apartmentIds), LocalDate.now(clock), user.id(), false);
    }

    public EmailQueueResult simulateFeeEmails(AppUser user, long periodId, Set<Long> apartmentIds) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        validate(periodId, Kind.FEE_NOTICE);
        return repository.queueFeeEmails(periodId, selectedApartments(apartmentIds), LocalDate.now(clock), user.id(), true);
    }

    public List<EmailAttempt> emailHistory(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        return repository.emailHistory();
    }

    private static Set<Long> selectedApartments(Set<Long> apartmentIds) {
        if (apartmentIds == null || apartmentIds.isEmpty()) throw new IllegalArgumentException("Hãy chọn căn hộ nhận thông báo.");
        return Set.copyOf(apartmentIds);
    }

    public Schedule schedule(AppUser user) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        return repository.schedule();
    }

    public void configure(AppUser user, boolean enabled, int days) throws SQLException {
        AccessRules.requireAnyRole(user, Role.ADMIN, Role.ACCOUNTANT);
        if (days < 1 || days > 30) throw new IllegalArgumentException("Chu kỳ phải từ 1 đến 30 ngày.");
        repository.configure(enabled, days);
    }

    public int runScheduledReminders() throws SQLException {
        return repository.runSchedule(LocalDate.now(clock));
    }

    private static void validate(long periodId, Kind kind) {
        if (periodId <= 0 || kind == null || kind == Kind.PAYMENT_RECEIVED) {
            throw new IllegalArgumentException("Hãy chọn kỳ thu và loại thông báo có thể gửi.");
        }
    }
}
