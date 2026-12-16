package com.bluemoon.web;

import static com.bluemoon.model.Domain.VIETNAM;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.Apartment;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.OccupancyStatus;
import com.bluemoon.model.Domain.RequestCategory;
import com.bluemoon.model.Domain.RequestStatus;
import com.bluemoon.model.Domain.ResidenceStatus;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.ResidentDirectoryEntry;
import com.bluemoon.model.Domain.ResidentRequest;
import com.bluemoon.model.Domain.ResidentRequestInput;
import com.bluemoon.model.Domain.VehicleType;
import com.bluemoon.service.ApartmentService;
import com.bluemoon.service.ResidenceChangeService;
import com.bluemoon.service.ResidentRequestService;
import com.bluemoon.service.ResidentService;
import com.bluemoon.service.ResidentService.DirectoryFilter;
import com.bluemoon.service.VehicleService;
import com.bluemoon.ui.ResidentRosterExporter;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.bluemoon.model.Domain.Role.ACCOUNTANT;
import static com.bluemoon.model.Domain.Role.ADMIN;
import static com.bluemoon.model.Domain.Role.RESIDENT;
import static com.bluemoon.web.WebHtml.area;
import static com.bluemoon.web.WebHtml.check;
import static com.bluemoon.web.WebHtml.details;
import static com.bluemoon.web.WebHtml.enums;
import static com.bluemoon.web.WebHtml.hidden;
import static com.bluemoon.web.WebHtml.input;
import static com.bluemoon.web.WebHtml.optionMap;
import static com.bluemoon.web.WebHtml.section;
import static com.bluemoon.web.WebHtml.select;
import static com.bluemoon.web.WebHtml.table;
import static com.bluemoon.web.WebHtml.text;

final class RecordPages {
    private static final String APARTMENTS = "/apartments";
    private static final String RESIDENTS = "/residents";
    private static final int RESIDENT_PAGE_SIZE = 25;
    private static final String RESIDENCE = "/residence";
    private static final String VEHICLES = "/vehicles";
    private static final String REQUESTS = "/requests";

    private static final Map<OccupancyStatus, String> OCCUPANCY = enums(OccupancyStatus.class);
    private static final Map<Gender, String> GENDERS = enums(Gender.class);
    private static final Map<HouseholdRelationship, String> RELATIONSHIPS = enums(HouseholdRelationship.class);
    private static final Map<ResidenceStatus, String> RESIDENCE_STATUSES = enums(ResidenceStatus.class);
    private static final Map<VehicleType, String> VEHICLE_TYPES = enums(VehicleType.class);
    private static final Map<RequestCategory, String> CATEGORIES = enums(RequestCategory.class);
    private static final Map<RequestStatus, String> REQUEST_STATUSES = enums(RequestStatus.class);

    private final ApartmentService apartments;
    private final ResidentService residents;
    private final ResidenceChangeService residence;
    private final VehicleService vehicles;
    private final ResidentRequestService requests;

    RecordPages(AppRepository repository) {
        apartments = new ApartmentService(repository);
        residents = new ResidentService(repository);
        residence = new ResidenceChangeService(repository);
        vehicles = new VehicleService(repository);
        requests = new ResidentRequestService(repository);
    }

    void register(WebApp app) {
        app.page(APARTMENTS, "Căn hộ", this::apartments, ADMIN, ACCOUNTANT, RESIDENT);
        app.action(APARTMENTS + "/save", APARTMENTS, this::saveApartment, ADMIN);

        app.page(RESIDENTS, "Nhân khẩu", this::residents, ADMIN, ACCOUNTANT, RESIDENT);
        app.action(RESIDENTS + "/save", RESIDENTS, this::saveResident, ADMIN);
        app.action(RESIDENTS + "/depart", RESIDENTS, v -> residents.recordDeparture(v.user(),
                v.id("apartmentId"), v.id("id"), date(v, "moveOutDate"), v.optionalId("replacementHeadId")), ADMIN);

        app.page(RESIDENCE, "Biến động cư trú", this::residence, ADMIN, ACCOUNTANT);
        app.action(RESIDENCE + "/record", RESIDENCE, v -> residence.record(v.user(), v.id("residentId"),
                choice(v, "status", ResidenceStatus.class), date(v, "startDate"), date(v, "endDate"), v.get("reason")), ADMIN);

        app.page(VEHICLES, "Phương tiện", this::vehicles, ADMIN);
        app.action(VEHICLES + "/register", VEHICLES, v -> vehicles.register(v.user(), v.id("apartmentId"),
                choice(v, "type", VehicleType.class), v.get("plate")), ADMIN);
        app.action(VEHICLES + "/deactivate", VEHICLES, v -> vehicles.deactivate(v.user(), v.id("id")), ADMIN);

        app.page(REQUESTS, "Yêu cầu và phản ánh", this::requests, ADMIN, RESIDENT);
        app.action(REQUESTS + "/save", REQUESTS, this::saveRequest, ADMIN, RESIDENT);
    }

    private String apartments(WebApp.View v) throws SQLException {
        List<Apartment> entries = apartments.list(v.user());
        boolean admin = v.user().role() == ADMIN;
        String editor = "";
        if (admin) {
            Long editId = v.optionalId("edit");
            Apartment current = editId == null ? new Apartment(null, "", "", null, "", "", LocalDate.now(VIETNAM),
                    OccupancyStatus.OCCUPIED, true) : entries.stream().filter(a -> a.id().equals(editId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy căn hộ."));
            editor = section(editId == null ? "Thêm căn hộ" : "Cập nhật căn hộ", v.form(APARTMENTS + "/save", "Lưu thông tin",
                    (editId == null ? "" : hidden("id", editId))
                            + input("code", "Mã căn hộ", "text", current.code(), true)
                            + hidden("locationProvided", true)
                            + input("location", "Vị trí căn hộ (tối đa 255 ký tự)", "text", current.location(), false)
                            + input("householdCode", "Mã hộ khẩu", "text", current.householdCode(), true)
                            + input("areaM2", "Diện tích (m²)", "text", current.areaM2(), true)
                            + input("householdName", "Chủ hộ", "text", current.householdName(), true)
                            + input("contactPhone", "Điện thoại", "tel", current.contactPhone(), true)
                            + input("moveInDate", "Ngày nhận nhà", "date", current.moveInDate(), true)
                            + input("householdMoveInDate", "Ngày hộ thực tế chuyển đến", "date", current.householdMoveInDate(), false)
                            + select("occupancyStatus", "Tình trạng căn hộ", current.occupancyStatus(), OCCUPANCY, true)
                            + check("active", "Tính phí cho các kỳ mới", current.active())
                            + "<p>Bỏ chọn sẽ ngừng tính phí cho các kỳ mới, khóa tài khoản cư dân của căn hộ, "
                            + "kết thúc các phiên đăng nhập và thu hồi xác minh số điện thoại.</p>"));
        }
        List<String> headers = new ArrayList<>(List.of("Căn hộ", "Tầng", "Vị trí", "Mã hộ", "Chủ hộ", "Điện thoại", "Diện tích (m²)",
                "Ngày nhận nhà", "Ngày hộ chuyển đến", "Tình trạng", "Tính phí"));
        if (admin) headers.add("Thao tác");
        var floors = entries.stream().map(Apartment::floor).distinct().sorted().toList();
        Integer selectedFloor = v.get("floor").isBlank() ? null : Integer.valueOf(v.get("floor"));
        String filter = select("floor", "Tầng", selectedFloor, optionMap(floors, n -> n,
                n -> n == 0 ? "Chưa xác định" : "Tầng " + n), false);
        var visible = entries.stream()
                .filter(a -> selectedFloor == null || a.floor() == selectedFloor)
                .filter(a -> matches(v.get("q"), a.code(), a.location(), a.householdCode(), a.householdName(), a.contactPhone()))
                .toList();
        var plan = new StringBuilder();
        ApartmentService.byFloor(visible).forEach((number, units) -> {
            plan.append("<h3>").append(number == 0 ? "Chưa xác định" : "Tầng " + number).append("</h3><ul class=\"floor\">");
            for (Apartment unit : units) {
                plan.append("<li>").append(admin ? recordLink(APARTMENTS, "edit", unit.id(), unit.code()) : text(unit.code()))
                        .append("<br>").append(text(OCCUPANCY.get(unit.occupancyStatus()))).append("</li>");
            }
            plan.append("</ul>");
        });
        List<List<String>> rows = visible.stream().map(a -> {
                    List<String> cells = row(a.code(), floor(a), a.location(), a.householdCode(), a.householdName(), a.contactPhone(),
                            a.areaM2(), a.moveInDate(), a.householdMoveInDate(), OCCUPANCY.get(a.occupancyStatus()),
                            a.active() ? "Có" : "Không");
                    if (admin) cells.add(recordLink(APARTMENTS, "edit", a.id(), "Sửa"));
                    return cells;
                }).toList();
        return editor + section("Danh sách căn hộ", search(v, APARTMENTS, "Mã căn hộ, vị trí, mã hộ, chủ hộ hoặc điện thoại", filter)
                + (visible.isEmpty() ? "" : details("Sơ đồ theo tầng", plan.toString()))
                + table("Danh sách căn hộ", headers, rows));
    }

    private void saveApartment(WebApp.View v) throws SQLException {
        BigDecimal areaM2;
        try {
            areaM2 = new BigDecimal(v.get("areaM2").trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Nhập diện tích bằng số, dùng dấu phẩy hoặc dấu chấm cho phần thập phân.");
        }
        // Older forms omit location. Only an explicit empty field should clear a stored value.
        String location = v.get("location");
        if (location.isEmpty() && !v.checked("locationProvided")) location = null;
        apartments.save(v.user(), new Apartment(v.optionalId("id"), v.get("code"), v.get("householdCode"), areaM2,
                v.get("householdName"), v.get("contactPhone"), date(v, "moveInDate"),
                choice(v, "occupancyStatus", OccupancyStatus.class), v.checked("active"), date(v, "householdMoveInDate"), location));
    }

    private String residents(WebApp.View v) throws SQLException, IOException {
        boolean admin = v.user().role() == ADMIN;
        ResidenceStatus status = choice(v, "status", ResidenceStatus.class);
        boolean includeDeparted = admin && v.checked("includeDeparted");
        var filter = new DirectoryFilter(v.get("q"), status, includeDeparted, LocalDate.now(VIETNAM));
        if ("xlsx".equals(v.get("format"))) {
            var rows = residents.exportRows(v.user(), filter);
            if (rows.isEmpty()) throw new IllegalArgumentException("Không có nhân khẩu phù hợp để xuất.");
            v.download("danh-sach-nhan-khau-" + filter.asOf() + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    ResidentRosterExporter.bytes(v.user(), rows, filter.asOf()));
            return "";
        }
        int page = v.get("page").isBlank() ? 1 : Integer.parseInt(v.get("page"));
        if (page < 1) throw new IllegalArgumentException("Trang không hợp lệ.");
        var result = residents.searchPage(v.user(), filter, page - 1, RESIDENT_PAGE_SIZE);
        if (page > 1 && result.rows().isEmpty()) {
            page = 1;
            result = residents.searchPage(v.user(), filter, 0, RESIDENT_PAGE_SIZE);
        }
        String query = RESIDENTS + "?q=" + URLEncoder.encode(filter.term(), StandardCharsets.UTF_8)
                + (status == null ? "" : "&status=" + status.name()) + (includeDeparted ? "&includeDeparted=on" : "");
        String pageUrl = query + "&page=" + page;
        String editor = "";
        if (admin) {
            Long editId = v.optionalId("edit");
            Long departId = v.optionalId("depart");
            Long selectedId = editId == null ? departId : editId;
            if (selectedId != null) {
                var entry = result.rows().stream()
                        .filter(item -> item.resident() != null && item.resident().moveOutDate() == null
                                && item.resident().id().equals(selectedId))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân khẩu đang ở."));
                editor = editId == null ? departureForm(v, entry) : residentForm(v, entry, Map.of());
            } else {
                var options = activeApartments(apartments.list(v.user()));
                editor = options.isEmpty() ? "" : residentForm(v, null, options);
            }
        }
        String filters = select("status", "Trạng thái cư trú", status, RESIDENCE_STATUSES, false)
                + (admin ? check("includeDeparted", "Hiện nhân khẩu đã chuyển đi", includeDeparted) : "");
        long pages = Math.max(1, Math.ceilDiv(result.total(), RESIDENT_PAGE_SIZE));
        String links = "<p>Trang " + page + "/" + pages + ", " + result.residentCount() + " nhân khẩu"
                + (page > 1 ? ". " + recordLink(query, "page", page - 1, "Trang trước") : "")
                + (page < pages ? ". " + recordLink(query, "page", page + 1L, "Trang sau") : "")
                + (admin && result.residentCount() > 0 ? ". <a href=\"" + text(query + "&format=xlsx")
                        + "\">Tải danh sách nhân khẩu theo bộ lọc (XLSX)</a>" : "") + "</p>";
        return editor + section("Danh sách nhân khẩu", search(v, RESIDENTS, "Mã căn hộ, tầng, vị trí, họ tên hoặc CCCD / CMND", filters)
                + links + table("Danh sách nhân khẩu", List.of("Căn hộ", "Tầng", "Vị trí căn hộ", "Mã hộ", "Họ tên", "Quan hệ", "Cư trú", "Hồ sơ"),
                result.rows().stream().map(entry -> residentRow(entry, admin, pageUrl)).toList()));
    }

    private static List<String> residentRow(ResidentDirectoryEntry entry, boolean admin, String pageUrl) {
        Apartment a = entry.apartment();
        Resident r = entry.resident();
        if (r == null) {
            return row(a.code(), floor(a), a.location(), a.householdCode(), "Chưa đăng ký", "", "", "");
        }
        String status = r.moveOutDate() != null ? "Đã chuyển đi" : entry.residenceStatus() == null
                ? "Chưa ghi nhận" : RESIDENCE_STATUSES.get(entry.residenceStatus());
        var cells = row(a.code(), floor(a), a.location(), a.householdCode(), r.fullName(), RELATIONSHIPS.get(r.relationship()), status);
        String actions = admin && r.moveOutDate() == null
                ? "<p>" + recordLink(pageUrl, "edit", r.id(), "Sửa") + " · "
                        + recordLink(pageUrl, "depart", r.id(), "Chuyển đi") + "</p>" : "";
        cells.add(details("Chi tiết", facts("Giới tính", GENDERS.get(r.gender()), "Ngày sinh", r.dateOfBirth(),
                "CCCD / CMND", r.nationalId(), "Điện thoại liên hệ", a.contactPhone(), "Ngày chuyển đến", r.moveInDate(),
                "Ngày chuyển đi", r.moveOutDate()) + actions));
        return cells;
    }

    private static String residentForm(WebApp.View v, ResidentDirectoryEntry entry, Map<?, String> options) {
        boolean creating = entry == null;
        Resident current = creating ? new Resident(null, 0, "", null, null, "", null, LocalDate.now(VIETNAM)) : entry.resident();
        String apartment = creating ? select("apartmentId", "Căn hộ", null, options, true)
                : hidden("id", current.id()) + hidden("apartmentId", current.apartmentId())
                        + facts("Căn hộ", entry.apartment().code());
        return section(creating ? "Thêm nhân khẩu" : "Cập nhật nhân khẩu", v.form(RESIDENTS + "/save", "Lưu hồ sơ", apartment
                + input("fullName", "Họ và tên", "text", current.fullName(), true)
                + input("dateOfBirth", "Ngày sinh", "date", current.dateOfBirth(), true)
                + select("gender", "Giới tính", current.gender(), GENDERS, true)
                + input("nationalId", "CCCD / CMND (bắt buộc từ 14 tuổi)", "text", current.nationalId(), false)
                + select("relationship", "Quan hệ với chủ hộ", current.relationship(), RELATIONSHIPS, true)
                + input("moveInDate", "Ngày chuyển đến", "date", current.moveInDate(), true)
                + check("replaceHead", "Đồng ý thay chủ hộ hiện tại nếu chọn quan hệ Chủ hộ", false)));
    }

    private String departureForm(WebApp.View v, ResidentDirectoryEntry entry) throws SQLException {
        Resident resident = entry.resident();
        String successor = "";
        if (resident.relationship() == HouseholdRelationship.HEAD) {
            var members = residents.list(v.user(), resident.apartmentId()).stream()
                    .filter(member -> !member.id().equals(resident.id())).toList();
            if (!members.isEmpty()) {
                successor = select("replacementHeadId", "Chủ hộ mới", null,
                        optionMap(members, Resident::id, Resident::fullName), true);
            }
        }
        return section("Ghi nhận chuyển đi", facts("Nhân khẩu", resident.fullName(), "Căn hộ", entry.apartment().code())
                + v.form(RESIDENTS + "/depart", "Xác nhận chuyển đi", hidden("id", resident.id())
                + hidden("apartmentId", resident.apartmentId())
                + input("moveOutDate", "Ngày chuyển đi", "date", LocalDate.now(VIETNAM), true) + successor));
    }

    private void saveResident(WebApp.View v) throws SQLException {
        residents.save(v.user(), new Resident(v.optionalId("id"), v.id("apartmentId"), v.get("fullName"),
                date(v, "dateOfBirth"), choice(v, "gender", Gender.class), v.get("nationalId"),
                choice(v, "relationship", HouseholdRelationship.class), date(v, "moveInDate")), v.checked("replaceHead"));
    }

    private String residence(WebApp.View v) throws SQLException {
        var entries = residence.list(v.user());
        String editor = "";
        if (v.user().role() == ADMIN) {
            var people = residents.search(v.user(), "").stream().filter(entry -> entry.resident() != null).toList();
            if (!people.isEmpty()) {
                editor = section("Ghi nhận biến động cư trú", v.form(RESIDENCE + "/record", "Ghi nhận",
                        select("residentId", "Nhân khẩu", null, optionMap(people, entry -> entry.resident().id(),
                                entry -> entry.apartment().code() + ", " + entry.resident().fullName()), true)
                                + select("status", "Trạng thái cư trú", null, RESIDENCE_STATUSES, true)
                                + input("startDate", "Ngày bắt đầu", "date", LocalDate.now(VIETNAM), true)
                                + input("endDate", "Ngày kết thúc", "date", null, false)
                                + area("reason", "Lý do", "", true)));
            }
        }
        return editor + section("Lịch sử biến động cư trú", table("Lịch sử biến động cư trú", List.of("Nhân khẩu", "Căn hộ", "Trạng thái", "Từ ngày",
                "Đến ngày", "Lý do", "Người ghi nhận", "Thời điểm ghi nhận"), entries.stream()
                .map(change -> row(change.residentName(), change.apartmentCode(), RESIDENCE_STATUSES.get(change.status()),
                        change.startDate(), change.endDate(), change.reason(), change.recordedBy(), change.recordedAt())).toList()));
    }

    private String vehicles(WebApp.View v) throws SQLException {
        var options = activeApartments(apartments.list(v.user()));
        String editor = options.isEmpty() ? "" : section("Đăng ký phương tiện", v.form(VEHICLES + "/register", "Đăng ký",
                select("apartmentId", "Căn hộ", null, options, true)
                        + select("type", "Loại phương tiện", null, VEHICLE_TYPES, true)
                        + input("plate", "Biển số", "text", "", true)));
        String term = v.get("q");
        var rows = vehicles.list(v.user()).stream()
                .filter(vehicle -> matches(term, vehicle.licensePlate(), vehicle.apartmentCode(), vehicle.householdName()))
                .map(vehicle -> {
                    var cells = row(vehicle.apartmentCode(), vehicle.householdName(), VEHICLE_TYPES.get(vehicle.type()),
                            vehicle.licensePlate(), vehicle.active() ? "Đang đăng ký" : "Đã ngừng đăng ký");
                    cells.add(vehicle.active() ? details("Ngừng đăng ký", v.form(VEHICLES + "/deactivate", "Xác nhận ngừng đăng ký",
                            hidden("id", vehicle.id()))) : "");
                    return cells;
                }).toList();
        return editor + section("Danh sách phương tiện", search(v, VEHICLES, "Biển số, căn hộ hoặc chủ hộ", "")
                + table("Danh sách phương tiện", List.of("Căn hộ", "Chủ hộ", "Loại phương tiện", "Biển số", "Trạng thái", "Thao tác"), rows));
    }

    private String requests(WebApp.View v) throws SQLException {
        var entries = requests.list(v.user());
        boolean admin = v.user().role() == ADMIN;
        Long editId = admin ? v.optionalId("edit") : null;
        String editor;
        if (editId != null) {
            ResidentRequest current = entries.stream().filter(request -> request.id() == editId).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu."));
            editor = requestForm(v, current, Map.of());
        } else {
            var options = activeApartments(apartments.list(v.user()));
            editor = options.isEmpty() ? "<p>Chưa có căn hộ đang hoạt động để gửi yêu cầu.</p>" : requestForm(v, null, options);
        }
        String term = v.get("q");
        RequestStatus status = choice(v, "status", RequestStatus.class);
        var rows = entries.stream()
                .filter(request -> status == null || request.status() == status)
                .filter(request -> matches(term, request.apartmentCode(), request.reporterName(), request.subject()))
                .map(request -> {
                    var cells = row(request.apartmentCode(), request.reporterName(), CATEGORIES.get(request.category()),
                            request.subject(), REQUEST_STATUSES.get(request.status()), request.updatedAt());
                    cells.add(details("Chi tiết", facts("Ngày gửi", request.createdAt(), "Nội dung", request.description(),
                            "Phản hồi của Ban quản trị", request.handlingNote())
                            + (admin ? recordLink(REQUESTS, "edit", request.id(), "Cập nhật yêu cầu") : "")));
                    return cells;
                }).toList();
        return editor + section("Danh sách yêu cầu", search(v, REQUESTS, "Căn hộ, người báo hoặc tiêu đề",
                select("status", "Trạng thái", status, REQUEST_STATUSES, false))
                + table("Danh sách yêu cầu và phản ánh", List.of("Căn hộ", "Người báo", "Nhóm", "Tiêu đề", "Trạng thái", "Cập nhật gần nhất", "Hồ sơ"), rows));
    }

    private static String requestForm(WebApp.View v, ResidentRequest current, Map<?, String> options) {
        boolean resident = v.user().role() == RESIDENT;
        boolean creating = current == null;
        String title = resident ? "Gửi yêu cầu" : creating ? "Tiếp nhận yêu cầu" : "Cập nhật yêu cầu";
        String apartment = creating ? select("apartmentId", "Căn hộ", resident ? v.user().apartmentId() : null, options, true)
                : hidden("id", current.id()) + hidden("apartmentId", current.apartmentId()) + facts("Căn hộ", current.apartmentCode());
        return section(title, v.form(REQUESTS + "/save", resident ? title : "Lưu yêu cầu", apartment
                + (resident ? facts("Người báo", v.user().displayName())
                        : input("reporterName", "Người báo", "text", creating ? "" : current.reporterName(), true))
                + select("category", "Nhóm yêu cầu", creating ? null : current.category(), CATEGORIES, true)
                + input("subject", "Tiêu đề", "text", creating ? "" : current.subject(), true)
                + area("description", "Nội dung", creating ? "" : current.description(), true)
                + (creating ? "" : select("status", "Trạng thái", current.status(), REQUEST_STATUSES, true))
                + (resident ? "" : area("handlingNote", "Phản hồi của Ban quản trị", creating ? "" : current.handlingNote(), false))));
    }

    private void saveRequest(WebApp.View v) throws SQLException {
        Long id = v.optionalId("id");
        requests.save(v.user(), new ResidentRequestInput(id, v.id("apartmentId"), v.get("reporterName"),
                choice(v, "category", RequestCategory.class), v.get("subject"), v.get("description"),
                id == null ? RequestStatus.RECEIVED : choice(v, "status", RequestStatus.class), v.get("handlingNote")));
    }

    private static Map<?, String> activeApartments(List<Apartment> entries) {
        return optionMap(entries.stream().filter(Apartment::active).toList(), Apartment::id,
                apartment -> apartment.code() + ", " + apartment.householdName());
    }

    private static Object floor(Apartment apartment) {
        return apartment.floor() == 0 ? "Chưa xác định" : apartment.floor();
    }

    private static <E extends Enum<E>> E choice(WebApp.View v, String key, Class<E> type) {
        String value = v.get(key);
        if (value.isBlank()) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Giá trị đã chọn không hợp lệ.");
        }
    }

    private static LocalDate date(WebApp.View v, String key) {
        String value = v.get(key);
        if (value.isBlank()) return null;
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Ngày không hợp lệ.");
        }
    }

    private static List<String> row(Object... values) {
        List<String> cells = new ArrayList<>();
        for (Object value : values) cells.add(value == null ? "" : text(value));
        return cells;
    }

    private static String facts(Object... pairs) {
        StringBuilder html = new StringBuilder("<dl>");
        for (int i = 0; i < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            html.append("<dt>").append(text(pairs[i])).append("</dt><dd>")
                    .append(value == null || value.toString().isBlank() ? "Không có" : text(value)).append("</dd>");
        }
        return html.append("</dl>").toString();
    }

    private static String recordLink(String path, String parameter, long id, String label) {
        String url = path + (path.contains("?") ? "&" : "?") + parameter + "=" + id;
        return "<a href=\"" + text(url) + "\">" + text(label) + "</a>";
    }

    private static String search(WebApp.View v, String path, String label, String filters) {
        return "<form method=\"get\" action=\"" + path + "\">" + input("q", label, "search", v.get("q"), false)
                + filters + "<button type=\"submit\">Tìm kiếm</button></form>";
    }

    private static boolean matches(String query, String... values) {
        String term = query.trim().toLowerCase(Locale.ROOT);
        return term.isEmpty() || Arrays.stream(values).anyMatch(value -> value != null && value.toLowerCase(Locale.ROOT).contains(term));
    }
}
