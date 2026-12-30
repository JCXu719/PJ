package com.campus.app;

import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class M2SubmissionTest {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    String day = LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(2).toString();

    @BeforeEach
    void prepare() {
        db.update("""
                INSERT INTO d_room(id,room_code,room_name,campus,building,room_type,capacity)
                VALUES(8801,'M2TEST','联调教室','测试校区','实验楼','CLASSROOM',30)
                """);
        for (int day=1; day<=7; day++) db.update("""
                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,?,'08:00','20:00')
                """, day);
        db.update("""
                INSERT INTO m2_approval_rule(id,rule_code,rule_name,approval_timeout_minutes,status,created_at,updated_at)
                VALUES(8801,'M2TEST','联调规则',60,'启用',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_approval_rule_step(rule_id,step_no,step_name,approver_role_id,scope_type,created_at,updated_at)
                VALUES(8801,1,'院系审批',3,'院系',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),(8801,2,'教室审批',4,'教室',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
    }

    ResultActions submit(int count) throws Exception {
        String body = """
                {"roomId":"8801","organizationName":"测试","purpose":"讨论","participantCount":%d,
                 "startAt":"%sT10:00:00+08:00","endAt":"%sT11:00:00+08:00","requestId":"m2-test-key"}
                """.formatted(count,day,day);
        return mvc.perform(post("/api/v1/classroom-applications").contentType("application/json")
                .header("Authorization", "Bearer "+auth.login(new LoginRequest("teacher01","Demo@123")).accessToken())
                .content(body));
    }

    @Test
    void limitsListingToTeacherDepartmentAndChecksTime() throws Exception {
        db.update("""
                INSERT INTO d_room(id,room_code,room_name,campus,room_type,capacity,department_id)
                VALUES(8802,'OTHER','其他院系','测试校区','CLASSROOM',40,7)
                """);
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/classroom-availability").param("campus","测试校区")
                .param("startAt",day+"T10:00:00+08:00").param("endAt",day+"T11:00:00+08:00")
                .header("Authorization", "Bearer "+auth.login(new LoginRequest("teacher01","Demo@123")).accessToken());
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].available").value(true));
    }

    @Test
    void createsOneChainAndReplaysIdenticalSubmission() throws Exception {
        submit(30).andExpect(status().isCreated()).andExpect(jsonPath("$.currentStepNo").value(1));
        submit(30).andExpect(status().isOk());
        submit(29).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_REQUEST_CONFLICT"));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM m2_approval_task WHERE scope_ref_id IN (2,8801)", Integer.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM m2_event_outbox WHERE event_type='申请提交'", Integer.class));
    }

    @Test
    void rejectsOverCapacityMissingRuleAndSeatConflict() throws Exception {
        submit(31).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_ROOM_UNAVAILABLE"));
        db.update("UPDATE m2_approval_rule SET status='停用' WHERE id=8801");
        submit(5).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_RULE_UNAVAILABLE"));
        db.update("""
                INSERT INTO m1_seat_constraint(room_id,seat_id,source_module,source_id,start_time,end_time)
                VALUES(8801,99,'M1','9001',?,?)
                """,day+" 10:00:00",day+" 11:00:00");
        submit(5).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_ROOM_UNAVAILABLE"));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM m2_classroom_application WHERE room_id=8801", Integer.class));
    }

    @Autowired com.campus.m2.ResourceSync sync;

    long approvedChain() throws Exception {
        submit(5).andExpect(status().isCreated());
        long id = db.queryForObject("SELECT id FROM m2_classroom_application WHERE room_id=8801", Long.class);
        int version = 0;
        for (String username : java.util.List.of("approver01","classroom01")) {
            long task = db.queryForObject("""
                    SELECT id FROM m2_approval_task WHERE application_id=? AND status='待处理'
                    """, Long.class,id);
            mvc.perform(post("/api/v1/classroom-applications/"+id+"/approve")
                    .header("Authorization","Bearer "+auth.login(new LoginRequest(username,"Demo@123")).accessToken())
                    .contentType("application/json").content("{\"taskId\":\""+task+"\",\"version\":"+version+"}"))
                    .andExpect(status().isNoContent());
            version++;
        }
        return id;
    }

    private boolean installed() {
        return org.springframework.util.ClassUtils.isPresent("com.campus.m1.ClassroomOccupationService",getClass().getClassLoader());
    }

    @Test
    void onlyApprovesWithConfirmedM1Occupation() throws Exception {
        long id = approvedChain();
        sync.scan();
        sync.scan();
        assertEquals(installed() ? "已批准" : "资源确认中",
                db.queryForObject("SELECT status FROM m2_classroom_application WHERE id=?",String.class,id));
        assertEquals(installed() ? 1 : 0, db.queryForObject("""
                SELECT COUNT(*) FROM m1_seat_constraint WHERE source_module='M2' AND source_id=? AND status='ACTIVE'
                """, Integer.class,Long.toString(id)));
    }

    @Test
    void preservesLatePersonalReservation() throws Exception {
        long id = approvedChain();
        db.update("""
                INSERT INTO m1_seat_constraint(room_id,seat_id,source_module,source_id,start_time,end_time)
                VALUES(8801,99,'M1','9001',?,?)
                """,day+" 10:00:00",day+" 11:00:00");
        sync.scan();
        assertEquals(installed() ? "资源冲突" : "资源确认中",
                db.queryForObject("SELECT status FROM m2_classroom_application WHERE id=?",String.class,id));
        assertEquals("ACTIVE",db.queryForObject("""
                SELECT status FROM m1_seat_constraint WHERE source_module='M1' AND source_id='9001'
                """,String.class));
    }

    @Test
    void consumesOnlyLatestReleaseAndKeepsOtherConstraints() throws Exception {
        long id = approvedChain();
        sync.scan();
        int version = db.queryForObject("SELECT version FROM m2_classroom_application WHERE id=?",Integer.class,id);
        mvc.perform(post("/api/v1/classroom-applications/"+id+"/cancel")
                .header("Authorization","Bearer "+auth.login(new LoginRequest("teacher01","Demo@123")).accessToken())
                .contentType("application/json").content("{\"reason\":\"计划调整\",\"version\":"+version+"}"))
                .andExpect(status().isNoContent());
        db.update("""
                INSERT INTO m1_seat_constraint(room_id,seat_id,source_module,source_id,start_time,end_time)
                VALUES(8801,99,'M1','9001',?,?)
                """,day+" 10:00:00",day+" 11:00:00");
        sync.scan();
        sync.scan();
        assertEquals(installed() ? "已释放" : "释放处理中",
                db.queryForObject("SELECT resource_status FROM m2_classroom_application WHERE id=?",String.class,id));
        assertEquals("ACTIVE", db.queryForObject(
                "SELECT status FROM m1_seat_constraint WHERE source_module='M1' AND source_id='9001'",String.class));
        assertEquals(0,db.queryForObject("""
                SELECT COUNT(*) FROM m1_seat_constraint WHERE source_module='M2' AND source_id=? AND status='ACTIVE'
                """,Integer.class,Long.toString(id)));
    }

    @Autowired com.campus.m2.ApplicationEvents events;

    @Test
    void alertOnlyTargetsGlobalOperatorsWhileCurrentRevisionFailed() throws Exception {
        long id = approvedChain();
        db.update("UPDATE m2_classroom_application SET resource_status='同步失败' WHERE id=?",id);
        events.alertOperators(id,1);
        assertTrue(events.stillNeeded(Long.toString(id),"SYNC-1",105));
        assertFalse(events.stillNeeded(Long.toString(id),"SYNC-1",102));
        assertEquals(1,db.queryForObject("""
                SELECT COUNT(*) FROM m2_event_outbox WHERE application_id=? AND event_type='资源同步异常'
                """,Integer.class,id));
        db.update("UPDATE m2_classroom_application SET resource_revision=2 WHERE id=?",id);
        assertFalse(events.stillNeeded(Long.toString(id),"SYNC-1",105));
    }
}
