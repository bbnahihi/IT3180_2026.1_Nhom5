package com.bluemoon.service;

import com.bluemoon.config.Database;
import com.bluemoon.dao.CommunityRepository;
import com.bluemoon.dao.CommunityRepository.Guest;
import com.bluemoon.dao.CommunityRepository.Poll;
import com.bluemoon.dao.CommunityRepository.Rating;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.TreeSet;

public final class CommunityService {
    private final CommunityRepository repository;

    public CommunityService(Database database) {
        repository = new CommunityRepository(database);
    }

    public List<Rating> ratings(AppUser user) throws SQLException {
        requireMember(user, Role.ADMIN, Role.RESIDENT);
        return repository.ratings(user);
    }

    public void rate(AppUser user, long request, int stars, String comment) throws SQLException {
        requireMember(user, Role.RESIDENT);
        checkId(request);
        String feedback = comment == null ? "" : comment.strip();
        if (stars < 1 || stars > 5 || feedback.length() > 500) {
            throw new IllegalArgumentException("Chọn từ 1 đến 5 sao và nhập nhận xét tối đa 500 ký tự.");
        }
        repository.rate(user, request, stars, feedback);
    }

    public List<Guest> guests(AppUser user) throws SQLException {
        requireMember(user, Role.ADMIN, Role.RESIDENT);
        return repository.guests(user);
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    public void registerGuest(AppUser user, String name, LocalDate arrival, LocalDate departure) throws SQLException {
        requireMember(user, Role.RESIDENT);
        if (arrival == null || departure == null || arrival.isBefore(today()) || !departure.isAfter(arrival)
                || departure.getYear() > 9999) {
            throw new IllegalArgumentException("Ngày đến từ hôm nay trở đi. Ngày đi phải sau ngày đến.");
        }
        repository.registerGuest(user, required(name, "Họ tên khách", 120), arrival, departure);
    }

    public void reviewGuest(AppUser user, long id, boolean approve) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        checkId(id);
        repository.reviewGuest(user, id, approve);
    }

    public List<Poll> polls(AppUser user) throws SQLException {
        requireMember(user, Role.ADMIN, Role.RESIDENT);
        return repository.polls(user);
    }

    public void createPoll(AppUser user, String question, String choices) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        String title = required(question, "Câu hỏi", 240);
        var options = (choices == null ? "" : choices).lines().filter(line -> !line.isBlank()).limit(9)
                .map(line -> required(line, "Phương án", 120)).toList();
        var distinct = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (options.size() < 2 || options.size() > 8 || !options.stream().allMatch(distinct::add)) {
            throw new IllegalArgumentException("Nhập từ 2 đến 8 phương án khác nhau, mỗi dòng một phương án.");
        }
        repository.createPoll(user, title, options);
    }

    public void closePoll(AppUser user, long id) throws SQLException {
        AccessRules.requireRole(user, Role.ADMIN);
        checkId(id);
        repository.closePoll(user, id);
    }

    public void vote(AppUser user, long poll, long option) throws SQLException {
        requireMember(user, Role.RESIDENT);
        checkId(poll);
        checkId(option);
        repository.vote(user, poll, option);
    }

    private static void requireMember(AppUser user, Role... roles) throws SQLException {
        AccessRules.requireAnyRole(user, roles);
        if (user.role() == Role.RESIDENT && (user.apartmentId() == null || user.apartmentId() < 1)) {
            throw new SecurityException("Tài khoản chưa gắn với căn hộ.");
        }
    }

    private static String required(String value, String field, int limit) {
        if (value == null || value.isBlank() || value.strip().length() > limit || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(field + " cần từ 1 đến " + limit + " ký tự trên một dòng.");
        }
        return value.strip();
    }

    private static void checkId(long id) {
        if (id <= 0) throw new IllegalArgumentException("Vui lòng chọn mục hợp lệ.");
    }
}
