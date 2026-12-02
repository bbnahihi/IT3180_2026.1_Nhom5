package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.config.DatabaseBootstrap;
import com.bluemoon.dao.AppRepository;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Gender;
import com.bluemoon.model.Domain.HouseholdRelationship;
import com.bluemoon.model.Domain.Resident;
import com.bluemoon.model.Domain.Role;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static com.bluemoon.model.Domain.ResidenceStatus.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ResidentDirectoryTest {
    @Test
    void filtersEffectiveHistoryWithoutExposingOtherHouseholds() throws Exception {
        String url = System.getenv("BLUEMOON_RESIDENCE_TEST_DB_URL");
        assumeTrue(url != null && url.matches("jdbc:mysql://(?:localhost|127\\.0\\.0\\.1):\\d+/bluemoon_residence_qa"),
                "Set an explicitly disposable local bluemoon_residence_qa database.");
        var database = new Database(url, System.getenv("BLUEMOON_RESIDENCE_TEST_DB_USER"),
                System.getenv("BLUEMOON_RESIDENCE_TEST_DB_PASSWORD"));
        new DatabaseBootstrap(database).initialize();
        try (var connection = database.openConnection(); var sql = connection.createStatement()) {
            sql.executeUpdate("""
                    INSERT INTO app_users(id, username, password_hash, display_name, role)
                    VALUES (1, 'test-admin', 'unused', 'Quản trị', 'ADMIN')
                    """);
            sql.executeUpdate("""
                    INSERT INTO apartments(id, code, household_code, area_m2, household_name, contact_phone, move_in_date)
                    VALUES (1, 'A101', 'H101', 48, 'Hộ Nguyễn', '0900000000', '2020-01-01'),
                           (2, 'B201', 'H201', 48, 'Hộ Trần', '0900000001', '2020-01-01'),
                           (3, 'B202', 'H202', 48, 'Hộ trống', '0900000002', '2020-01-01')
                    """);
            sql.executeUpdate("""
                    INSERT INTO residents(id, apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date)
                    VALUES (1, 1, 'Nguyễn Văn An', '1990-01-01', 'MALE', '000000000001', 'HEAD', '2020-01-01'),
                           (2, 2, 'Trần Thị Bình', '1990-01-01', 'FEMALE', NULL, 'HEAD', '2020-01-01'),
                           (3, 1, 'Nguyễn Văn Đạt', '1990-01-01', 'MALE', NULL, 'OTHER', '2020-01-01')
                    """);
            try {
                var repository = new AppRepository(database);
                var directory = new ResidentService(repository);
                var history = new ResidenceChangeService(repository);
                var admin = new AppUser(1, "test-admin", "Quản trị", Role.ADMIN);
                var resident = new AppUser(2, "test-resident", "Cư dân", Role.RESIDENT, 1L);
                LocalDate today = LocalDate.now();
                history.record(admin, 1, PERMANENT_RESIDENCE, today.minusYears(1), null, "Thường trú");
                history.record(admin, 1, TEMPORARY_RESIDENCE, today, today, "Dòng cùng ngày");
                history.record(admin, 1, TEMPORARY_ABSENCE, today, today, "Công tác");
                history.record(admin, 1, TEMPORARY_RESIDENCE, today.plusDays(2), null, "Tạm trú sắp tới");
                history.record(admin, 2, TEMPORARY_RESIDENCE, today.minusDays(1), null, "Hợp đồng thuê");

                assertEquals(List.of(1L), directory.search(admin, "nguyen van an", TEMPORARY_ABSENCE)
                        .stream().map(entry -> entry.resident().id()).toList());
                assertEquals(List.of(2L), directory.search(admin, "b201", TEMPORARY_RESIDENCE)
                        .stream().map(entry -> entry.resident().id()).toList());
                assertTrue(directory.search(resident, "B201", null).isEmpty());
                assertTrue(directory.search(resident, "", TEMPORARY_RESIDENCE).isEmpty());
                assertEquals(4, directory.search(admin, "", null).size());
                assertNull(directory.search(admin, "nguyen van dat", null).getFirst().residenceStatus());
                assertEquals(5, history.list(admin).size());
                assertEquals(PERMANENT_RESIDENCE,
                        repository.listResidentDirectory(1L, today.minusDays(1)).getFirst().residenceStatus());
                assertEquals(PERMANENT_RESIDENCE,
                        repository.listResidentDirectory(1L, today.plusDays(1)).getFirst().residenceStatus());

                assertThrows(SecurityException.class, () -> directory.recordDeparture(resident, 1, 1, today, 3L));
                assertThrows(IllegalArgumentException.class, () -> directory.recordDeparture(admin, 1, 1, today, null));
                assertThrows(IllegalArgumentException.class, () -> directory.recordDeparture(admin, 1, 1, today, 2L));
                assertThrows(IllegalArgumentException.class, () -> directory.recordDeparture(admin, 1, 1, today.plusDays(1), 3L));
                assertThrows(IllegalArgumentException.class, () -> directory.recordDeparture(admin, 1, 1, LocalDate.of(2019, 12, 31), 3L));
                var arrival = new Resident(null, 3L, "Nguyễn Văn An", LocalDate.of(1990, 1, 1),
                        Gender.MALE, "000000000001", HouseholdRelationship.HEAD, today);
                assertThrows(IllegalArgumentException.class, () -> directory.save(admin, arrival, false));
                directory.recordDeparture(admin, 1, 1, today, 3L);
                assertEquals(List.of(3L), directory.list(resident, 1).stream().map(value -> value.id()).toList());
                assertEquals(HouseholdRelationship.HEAD, directory.list(admin, 1).getFirst().relationship());
                var departed = directory.search(admin, "nguyen van an", null, true).getFirst().resident();
                assertEquals(today, departed.moveOutDate());
                assertEquals(HouseholdRelationship.HEAD, departed.relationship());
                directory.save(admin, arrival, false);
                assertEquals(3L, directory.search(admin, "nguyen van an", null).getFirst().apartment().id());
                assertEquals(2, directory.search(admin, "nguyen van an", null, true).size());
                assertThrows(IllegalArgumentException.class,
                        () -> history.record(admin, 1, TEMPORARY_ABSENCE, today, null, "Công tác"));
                assertEquals(5, history.list(admin).size());
                assertTrue(directory.search(resident, "nguyen van an", null, true).isEmpty());
                assertThrows(IllegalArgumentException.class, () -> directory.recordDeparture(admin, 1, 1, today, 3L));
                directory.recordDeparture(admin, 1, 3, today, null);
                assertTrue(directory.list(admin, 1).isEmpty());
            } finally {
                sql.executeUpdate("DELETE FROM residence_changes WHERE resident_id IN (1, 2, 3)");
                sql.executeUpdate("DELETE FROM residents WHERE apartment_id IN (1, 2, 3)");
                sql.executeUpdate("DELETE FROM apartments WHERE id IN (1, 2, 3)");
                sql.executeUpdate("DELETE FROM app_users WHERE id = 1");
            }
        }
    }
}
