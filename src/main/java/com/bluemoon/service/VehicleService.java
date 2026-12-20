package com.bluemoon.service;

import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.model.Domain.Vehicle;
import com.bluemoon.model.Domain.VehicleType;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import static com.bluemoon.model.Domain.VIETNAM;

public final class VehicleService {
    private final AppRepository repository;

    private final Clock clock;

    public VehicleService(AppRepository repository) {
        this(repository, Clock.system(VIETNAM));
    }

    public VehicleService(AppRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock.withZone(VIETNAM);
    }

    private void validateDate(LocalDate date) {
        if (date == null || date.getYear() < 1000 || date.isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Chọn ngày hợp lệ không sau hôm nay.");
        }
    }

    public List<Vehicle> list(AppUser user) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        return repository.listVehicles();
    }

    public List<Vehicle> list(AppUser user, String search) throws SQLException {
        var vehicles = list(user);
        if (search == null || search.isBlank()) return vehicles;
        String term = search.trim().toUpperCase(Locale.ROOT);
        String plate = compactPlate(term);
        return vehicles.stream().filter(v -> (!plate.isEmpty() && compactPlate(v.licensePlate()).contains(plate))
                || v.apartmentCode().toUpperCase(Locale.ROOT).contains(term)
                || v.householdName().toUpperCase(Locale.ROOT).contains(term)).toList();
    }

    private static String compactPlate(String plate) {
        return plate.replace(" ", "").replace(".", "").replace("-", "");
    }

    public void register(AppUser user, long apartmentId, VehicleType type, String plate) throws SQLException {
        register(user, apartmentId, type, plate, LocalDate.now(clock));
    }

    public void register(AppUser user, long apartmentId, VehicleType type, String plate, LocalDate start) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        validateDate(start);
        if (apartmentId <= 0 || type == null) throw new IllegalArgumentException("Chọn căn hộ và loại phương tiện.");
        String compact = plate == null ? "" : compactPlate(plate.trim().toUpperCase(Locale.ROOT));
        boolean motorcycleSeries = type == VehicleType.MOTORCYCLE && compact.matches("[0-9]{2}[A-Z][0-9]{6}");
        if (!motorcycleSeries && !compact.matches("[0-9]{2}[A-Z]{1,2}[0-9]{4,5}")) {
            throw new IllegalArgumentException("Biển số cần có dạng 30A-12345, 30AB-12345 hoặc 29B1-12345 với xe máy.");
        }
        int prefixLength = motorcycleSeries || Character.isLetter(compact.charAt(3)) ? 4 : 3;
        String normalizedPlate = compact.substring(0, prefixLength) + "-" + compact.substring(prefixLength);
        try {
            repository.registerVehicle(apartmentId, type, normalizedPlate, user.id(), start);
        } catch (SQLException exception) {
            if ("23000".equals(exception.getSQLState())) {
                throw new IllegalArgumentException("Biển số đang được đăng ký cho một phương tiện khác.", exception);
            }
            throw exception;
        }
    }

    public void deactivate(AppUser user, long vehicleId) throws SQLException {
        deactivate(user, vehicleId, LocalDate.now(clock));
    }

    public void deactivate(AppUser user, long vehicleId, LocalDate stop) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        validateDate(stop);
        if (vehicleId <= 0) throw new IllegalArgumentException("Chọn phương tiện cần ngừng đăng ký.");
        repository.deactivateVehicle(vehicleId, stop);
    }
}
