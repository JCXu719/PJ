package com.campus.app;

import static org.junit.jupiter.api.Assertions.*;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.AccountDirectory;
import com.campus.d.rbac.service.AuthService;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.dto.UpdateResourceStatusRequest;
import com.campus.d.space.service.RoomService;
import com.campus.d.space.service.SeatService;
import com.campus.m1.ClassroomOccupationService;
import com.campus.m1.M1Contracts.CreateReservationRequest;
import com.campus.m1.M1ReservationService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;

// M1-002: workers commit independent transactions. Run only on a disposable migrated database.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18089", "server.address=127.0.0.1",
                "d-space.rbac.base-url=http://127.0.0.1:18089"})
@EnabledIfEnvironmentVariable(named = "M1_TEST_CONCURRENCY_DB", matches = "true")
class M1ConcurrencyIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired AccountDirectory accounts;
    @Autowired AuthService auth;
    @Autowired M1ReservationService reservations;
    @Autowired ClassroomOccupationService occupation;
    @Autowired RoomService rooms;
    @Autowired SeatService seats;
    @MockBean TaskScheduler scheduler;

    private record Place(long room, long seat) {}
    private final LocalDate day = LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1);
    private CurrentUser student;
    private CurrentUser other;
    private Place place;

    @BeforeEach
    void setup() {
        assertEquals("m1_concurrency_test", db.queryForObject("SELECT DATABASE()", String.class));
        student = new CurrentUser(101L, "student01", accounts.roles(101));
        other = new CurrentUser(201L, "student02", accounts.roles(201));
        place = newPlace();
    }

    private Place newPlace() {
        String code = UUID.randomUUID().toString().substring(0, 20);
        db.update("INSERT INTO d_room(room_code,room_name,campus,room_type,capacity) VALUES (?,?,?,'CLASSROOM',1)",
                code, "并发测试", "测试校区");
        long room = db.queryForObject("SELECT id FROM d_room WHERE room_code=?", Long.class, code);
        db.update("INSERT INTO d_seat(room_id,seat_no) VALUES (?,'001')", room);
        db.update("INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time) VALUES (?,?,'07:00','22:00')",
                room, day.getDayOfWeek().getValue());
        return new Place(room, db.queryForObject("SELECT id FROM d_seat WHERE room_id=?", Long.class, room));
    }

    private String admin() {
        return "Bearer " + auth.login(new LoginRequest("admin01", "Demo@123")).accessToken();
    }

    private Runnable book(CurrentUser user, Place p, String start, String end, String key) {
        var request = new CreateReservationRequest(p.room, p.seat, day, start, end, key);
        return () -> reservations.create(user, request);
    }

    private String run(CyclicBarrier start, Runnable action) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            action.run();
            return "OK";
        } catch (ApiException error) {
            return error.getCode();
        }
    }

    private List<String> race(Runnable first, Runnable second) throws Exception {
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> run(start, first));
            var b = pool.submit(() -> run(start, second));
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private int active(Place p) {
        int count = db.queryForObject("SELECT COUNT(*) FROM m1_reservation WHERE room_id=? "
                + "AND status IN ('PENDING_CHECKIN','CHECKED_IN')", Integer.class, p.room);
        assertEquals(count, db.queryForObject("SELECT COUNT(*) FROM m1_seat_constraint WHERE room_id=? "
                + "AND source_module='M1' AND status='ACTIVE'", Integer.class, p.room));
        return count;
    }

    @Test
    void twoStudentsOneSeat() throws Exception {
        var result = race(book(student, place, "07:00", "09:00", "seat-a"),
                book(other, place, "08:00", "10:00", "seat-b"));
        assertTrue(result.containsAll(List.of("OK", "SEAT_OCCUPIED")), result::toString);
        assertEquals(1, active(place));
    }

    @Test
    void oneStudentAcrossRooms() throws Exception {
        Place another = newPlace();
        var result = race(book(student, place, "10:00", "12:00", "student-a"),
                book(student, another, "11:00", "13:00", "student-b"));
        assertTrue(result.containsAll(List.of("OK", "STUDENT_TIME_CONFLICT")), result::toString);
        assertEquals(1, active(place) + active(another));
    }

    @Test
    void replayCreatesOnlyOneRow() throws Exception {
        var request = book(student, place, "13:00", "14:00", "replay");
        assertEquals(List.of("OK", "OK"), race(request, request));
        assertEquals(1, active(place));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM m1_reservation WHERE request_key='replay'", Integer.class));
    }

    @Test
    void sharedKeyAcrossStudents() throws Exception {
        Place another = newPlace();
        var result = race(book(student, place, "14:00", "15:00", "shared"),
                book(other, another, "14:00", "15:00", "shared"));
        assertTrue(result.containsAll(List.of("OK", "IDEMPOTENCY_CONFLICT")), result::toString);
        assertEquals(1, active(place) + active(another));
    }

    @Test
    void seatDisableLeavesNoBooking() throws Exception {
        String token = admin();
        var result = race(book(student, place, "15:00", "16:00", "disable"), () -> seats.updateStatus(token,
                place.seat, new UpdateResourceStatusRequest(ResourceStatus.DISABLED, "测试停用")));
        assertEquals("OK", result.get(1));
        assertTrue(List.of("OK", "RESOURCE_UNAVAILABLE").contains(result.get(0)), result::toString);
        assertEquals("DISABLED", db.queryForObject("SELECT status FROM d_seat WHERE id=?", String.class, place.seat));
        assertEquals(0, active(place));
    }

    @Test
    void roomRetirementAndBookingAreExclusive() throws Exception {
        String token = admin();
        var result = race(book(student, place, "16:00", "17:00", "retire"), () -> rooms.updateStatus(token,
                place.room, new UpdateResourceStatusRequest(ResourceStatus.RETIRED, "测试注销")));
        boolean booked = result.get(0).equals("OK");
        assertEquals(booked ? List.of("OK", "ROOM_HAS_ACTIVE_RESERVATIONS")
                : List.of("RESOURCE_UNAVAILABLE", "OK"), result);
        assertEquals(booked ? "NORMAL" : "RETIRED",
                db.queryForObject("SELECT status FROM d_room WHERE id=?", String.class, place.room));
        assertEquals(booked ? 1 : 0, active(place));
    }

    @Test
    void wholeRoomOccupationWins() throws Exception {
        var result = race(book(student, place, "17:00", "19:00", "whole"),
                () -> occupation.occupyRoom("81", place.room, day.atTime(18, 0), day.atTime(20, 0), 107));
        assertEquals("OK", result.get(1));
        assertTrue(List.of("OK", "ROOM_OCCUPIED_BY_M2").contains(result.get(0)), result::toString);
        assertEquals(0, active(place));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM m1_seat_constraint WHERE room_id=? "
                + "AND source_module='M2' AND status='ACTIVE'", Integer.class, place.room));
    }
}
