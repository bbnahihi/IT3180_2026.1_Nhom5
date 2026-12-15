package com.bluemoon.service;

import static com.bluemoon.model.Domain.VIETNAM;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.ResidenceStatus;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.Role;

import java.sql.SQLException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Locale;

public final class ResidentService {
    private final AppRepository repository;

    public ResidentService(AppRepository repository) {
        this.repository = repository;
    }

    public List<ResidentDirectoryEntry> search(AppUser user, String term) throws SQLException {
        return search(user, term, null);
    }

    public List<ResidentDirectoryEntry> search(AppUser user, String term, ResidenceStatus status) throws SQLException {
        return search(user, term, status, false);
    }

    public List<ResidentDirectoryEntry> search(AppUser user, String term, ResidenceStatus status,
                                               boolean includeDeparted) throws SQLException {
        return directory(user, new DirectoryFilter(term, status, includeDeparted, LocalDate.now(VIETNAM)), null, false).rows();
    }

    public record DirectoryFilter(String term, ResidenceStatus status, boolean includeDeparted, LocalDate asOf) {
        public DirectoryFilter { term = term == null ? "" : term.trim(); }
        public String normalizedTerm() { return normalize(term); }
    }
    public record DirectoryPage(List<ResidentDirectoryEntry> rows, long total, long residentCount) {}

    public DirectoryPage searchPage(AppUser user, DirectoryFilter filter, int index, int size) throws SQLException {
        return directory(user, filter, new AppRepository.PageRequest(index, size), false);
    }

    public List<ResidentDirectoryEntry> exportRows(AppUser user, DirectoryFilter filter) throws SQLException {
        return directory(user, filter, null, true).rows();
    }

    private DirectoryPage directory(AppUser user, DirectoryFilter filter, AppRepository.PageRequest page,
                                    boolean export) throws SQLException {
        if (export) AccessRules.requireRole(user, Role.ADMIN);
        else AccessRules.requireSignedIn(user);
        Long apartmentId = user.role() == Role.RESIDENT ? user.apartmentId() : null;
        if (user.role() == Role.RESIDENT && apartmentId == null) return new DirectoryPage(List.of(), 0, 0);
        if (filter.includeDeparted() && user.role() != Role.ADMIN) {
            filter = new DirectoryFilter(filter.term(), filter.status(), false, filter.asOf());
        }
        return repository.residentDirectory(apartmentId, filter, page, export, apartmentId == null ? null : user.id());
    }

    public List<Resident> list(AppUser user, long apartmentId) throws SQLException {
        AccessRules.requireSignedIn(user);
        if (user.role() == Role.RESIDENT && !Long.valueOf(apartmentId).equals(user.apartmentId())) {
            throw new SecurityException("Bạn chỉ được xem nhân khẩu trong căn hộ của mình.");
        }
        return user.role() == Role.RESIDENT ? repository.listPersonalResidents(apartmentId, user.id())
                : repository.listResidents(apartmentId);
    }

    public void recordDeparture(AppUser user, long apartmentId, long residentId, LocalDate moveOutDate,
                                Long replacementHeadId) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        if (apartmentId <= 0 || residentId <= 0) throw new IllegalArgumentException("Chọn nhân khẩu cần ghi nhận.");
        if (moveOutDate == null || moveOutDate.isAfter(LocalDate.now(VIETNAM))) {
            throw new IllegalArgumentException("Chọn ngày chuyển đi không muộn hơn hôm nay.");
        }
        repository.recordResidentDeparture(apartmentId, residentId, moveOutDate, replacementHeadId);
    }

    public void save(AppUser user, Resident resident, boolean replaceHead) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        String fullName = resident.fullName() == null ? "" : resident.fullName().trim().replaceAll("\\s+", " ");
        if (!fullName.matches("[\\p{L} ]{2,50}")) {
            throw new IllegalArgumentException("Họ tên cần có từ 2 đến 50 ký tự chữ và khoảng trắng.");
        }
        LocalDate today = LocalDate.now(VIETNAM);
        if (resident.dateOfBirth() == null || !resident.dateOfBirth().isBefore(today)) {
            throw new IllegalArgumentException("Ngày sinh phải trước ngày hiện tại.");
        }
        if (resident.gender() == null) throw new IllegalArgumentException("Chọn giới tính.");
        String nationalId = resident.nationalId() == null || resident.nationalId().isBlank()
                ? null : resident.nationalId().trim();
        if (nationalId != null && !nationalId.matches("(?:[0-9]{9}|[0-9]{12})")) {
            throw new IllegalArgumentException("Số CCCD hoặc CMND gồm 9 hoặc 12 chữ số.");
        }
        if (Period.between(resident.dateOfBirth(), today).getYears() >= 14 && nationalId == null) {
            throw new IllegalArgumentException("Cư dân từ 14 tuổi trở lên cần có số CCCD hoặc CMND.");
        }
        if (resident.relationship() == null) throw new IllegalArgumentException("Chọn quan hệ với chủ hộ.");
        if (resident.moveInDate() == null || resident.moveInDate().isAfter(today)) {
            throw new IllegalArgumentException("Ngày chuyển đến không được lớn hơn ngày hiện tại.");
        }

        if (resident.moveInDate().isBefore(resident.dateOfBirth())) {
            throw new IllegalArgumentException("Ngày chuyển đến không được trước ngày sinh.");
        }
        var apartment = repository.listApartments().stream()
                .filter(value -> value.id() == resident.apartmentId())
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy căn hộ."));
        if (resident.id() == null && !apartment.active()) {
            throw new IllegalArgumentException("Không thể thêm nhân khẩu vào căn hộ đã ngừng hoạt động.");
        }

        List<Resident> household = repository.listResidents(resident.apartmentId());
        Resident current = household.stream().filter(value -> value.id().equals(resident.id())).findFirst().orElse(null);
        if (resident.id() != null && current == null) throw new IllegalArgumentException("Không tìm thấy nhân khẩu cần cập nhật.");
        Resident otherHead = household.stream().filter(value -> value.relationship() == HouseholdRelationship.HEAD
                && (resident.id() == null || !value.id().equals(resident.id()))).findFirst().orElse(null);
        if (resident.relationship() == HouseholdRelationship.HEAD && otherHead != null && !replaceHead) {
            throw new HouseholdHeadExistsException(otherHead.fullName());
        }
        if (resident.relationship() != HouseholdRelationship.HEAD && otherHead == null) {
            throw new IllegalArgumentException("Hộ đang có cư dân phải có đúng một chủ hộ.");
        }

        Resident normalized = new Resident(resident.id(), resident.apartmentId(), fullName, resident.dateOfBirth(),
                resident.gender(), nationalId, resident.relationship(), resident.moveInDate());
        try {
            repository.saveResident(normalized, replaceHead);
        } catch (SQLException exception) {
            if ("23000".equals(exception.getSQLState())) {
                throw new IllegalArgumentException("Số CCCD hoặc quan hệ chủ hộ đã tồn tại trong hệ thống.", exception);
            }
            throw exception;
        }
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String folded = value.trim().toLowerCase(Locale.ROOT).replace('đ', 'd');
        return Normalizer.normalize(folded, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }
}
