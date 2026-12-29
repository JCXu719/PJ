package com.campus.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Opt-in on a locally migrated demo database. All fixture and API writes share one rollback transaction. */
@SpringBootTest
@AutoConfigureMockMvc(printOnlyOnFailure = false, print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
@EnabledIfEnvironmentVariable(named = "M1_TEST_DEMO_DB", matches = "true")
@Transactional
class M1ViolationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate db;
    @MockBean TaskScheduler scheduler; // Don't launch another copy of the background jobs.
    private final String prefix = "m1-it-" + UUID.randomUUID();
    private final LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai")).withNano(0);
    private long correctedReservation;

    private String login(String user) {
        return "Bearer " + auth.login(new LoginRequest(user, "Demo@123")).accessToken();
    }

    private long room(int n, Integer dept) {
        String code = prefix.substring(0, 26) + n;
        db.update("INSERT INTO d_room(room_code,room_name,campus,room_type,department_id,capacity) "
                + "VALUES (?,?,?,'CLASSROOM',?,1)", code, "违约集成测试", "测试校区", dept);
        long id = db.queryForObject("SELECT id FROM d_room WHERE room_code=?", Long.class, code);
        db.update("INSERT INTO d_seat(room_id,seat_no) VALUES (?,'001')", id);
        return id;
    }

    private long fixture(int n, long room, long student) {
        var at = now.toLocalDate().atTime(8 + n, 0);
        db.update("""
                INSERT INTO m1_reservation(request_key,student_id,room_id,seat_id,start_time,end_time,
                    status,cancel_reason,cancelled_at)
                SELECT ?,?,room_id,id,?,?,'CANCELLED','NO_SHOW',? FROM d_seat WHERE room_id=? AND seat_no='001'
                """, prefix + n, student, at, at.plusHours(1), at.plusMinutes(15), room);
        long id = db.queryForObject("SELECT id FROM m1_reservation WHERE request_key=?", Long.class, prefix + n);
        db.update("INSERT INTO m1_violation(reservation_id,student_id,occurred_at) VALUES (?,?,?)",
                id, student, at.plusMinutes(15));
        return id;
    }

    private void credit(String token, int count, boolean restricted) throws Exception {
        mvc.perform(get("/api/v1/reservations/credit").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.monthlyNoShows").value(count))
                .andExpect(jsonPath("$.restricted").value(restricted));
    }

    @Test
    void scopeCorrectionAndCredit() throws Exception {
        String student = login("student01");
        String department = login("classroom02");
        String admin = login("admin01");
        credit(student, 0, false);
        long local = room(1, 1);
        long shared = room(2, null);
        fixture(1, local, 101);
        fixture(2, shared, 101);
        correctedReservation = fixture(3, local, 101);
        fixture(4, shared, 201);
        long violation = db.queryForObject("SELECT id FROM m1_violation WHERE reservation_id=?",
                Long.class, correctedReservation);
        db.update("""
                INSERT INTO m1_booking_restriction(student_id,restriction_type,period_start,
                    trigger_reservation_id,start_time,end_time) VALUES (101,'MONTHLY_NO_SHOW',?,?,?,?)
                """, now.toLocalDate().withDayOfMonth(1), correctedReservation, now, now.plusDays(7));
        credit(student, 3, true);
        String path = "/api/v1/violations";
        mvc.perform(get(path).param("studentId", "201").param("status", "VALID").header("Authorization", student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].studentId").value(101));
        mvc.perform(get(path).param("viewMode", "ADMIN").header("Authorization", student))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).param("viewMode", "ADMIN").param("studentId", "101").param("status", "VALID")
                        .param("size", "1").header("Authorization", department))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(violation));
        String endpoint = path + "/" + violation + "/correct";
        String reason = "核".repeat(255);
        String body = "{\"reason\":\"" + reason + "\"}";
        mvc.perform(patch(endpoint).header("Authorization", department).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch(endpoint).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.correctionReason").value(reason));
        credit(student, 2, false);
        assertEquals(1, auditCount());
        mvc.perform(patch(endpoint).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VIOLATION_ALREADY_REVOKED"));
    }

    private int auditCount() {
        return db.queryForObject("SELECT COUNT(*) FROM d_audit_log WHERE source_module='M1' "
                + "AND action='CORRECT_VIOLATION' AND business_id=?", Integer.class, Long.toString(correctedReservation));
    }

    @AfterTransaction
    void verifyRollback() {
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM m1_reservation WHERE request_key LIKE ?",
                Integer.class, prefix + "%"));
        if (correctedReservation != 0) assertEquals(0, auditCount());
    }
}
