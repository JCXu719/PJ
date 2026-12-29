package com.campus.app;

import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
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
class M2ActionTest {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    private static final String URL = "/api/v1/classroom-applications/901/";
    private static final String FIRST = "{\"taskId\":\"911\",\"version\":0,\"opinion\":\"同意\"}";

    @BeforeEach
    void setup() {
        db.update("""
                INSERT INTO m2_approval_rule(id,rule_code,rule_name,approval_timeout_minutes,created_at,updated_at)
                VALUES(901,'action-test','测试',60,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_classroom_application(id,application_no,applicant_id,department_id,room_id,
                  organization_name,purpose,participant_count,start_at,end_at,current_step_no,rule_id,rule_version,
                  deadline_at,request_id,request_hash,created_at,updated_at)
                VALUES(901,'A901',102,7,9,'测试','会议',5,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 2 DAY,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 3 DAY,1,901,1,
                  TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 1 DAY,'req901','test',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_approval_task(id,application_id,step_no,step_name,approver_role_id,scope_type,
                  scope_ref_id,status,activated_at,created_at,updated_at)
                VALUES(911,901,1,'院系',3,'院系',7,'待处理',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())),
                      (912,901,2,'教室',4,'教室',9,'未开始',NULL,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
    }

    private ResultActions act(String username, String action, String json) throws Exception {
        var request = post(URL + action).contentType("application/json").content(json);
        if (username != null) request.header("Authorization", "Bearer " +
                auth.login(new LoginRequest(username, "Demo@123")).accessToken());
        return mvc.perform(request);
    }

    private String state() {
        return db.queryForObject("SELECT status FROM m2_classroom_application WHERE id=901", String.class);
    }

    private int syncs() {
        return db.queryForObject("SELECT COUNT(*) FROM m2_resource_sync WHERE application_id=901", Integer.class);
    }

    @Test
    void advancesExactlyOneStepAndWaitsForResource() throws Exception {
        act("approver01", "approve", FIRST).andExpect(status().isNoContent());
        assertEquals("待审批", state());
        assertEquals(0, syncs());
        assertEquals("待处理", db.queryForObject("SELECT status FROM m2_approval_task WHERE id=912", String.class));
        act("approver01", "approve", FIRST).andExpect(status().isConflict());
        String last = FIRST.replace("911", "912").replace(":0", ":1");
        act("classroom01", "approve", last).andExpect(status().isNoContent());
        act("classroom01", "approve", last).andExpect(status().isConflict());
        assertEquals("资源确认中", state());
        assertEquals(1, syncs());
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM m2_application_log WHERE application_id=901", Integer.class));
        assertEquals(4, db.queryForObject("SELECT COUNT(*) FROM m2_event_outbox WHERE application_id=901", Integer.class));
    }

    @Test
    void refusesInvalidUnauthorizedStaleAndExpiredApproval() throws Exception {
        act(null, "approve", FIRST).andExpect(status().isUnauthorized());
        act("approver01", "approve", "{}").andExpect(status().isBadRequest());
        act("classroom01", "approve", FIRST).andExpect(status().isForbidden());
        act("approver01", "approve", FIRST.replace("911", "912")).andExpect(status().isConflict());
        db.update("UPDATE m2_classroom_application SET deadline_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()) WHERE id=901");
        act("approver01", "approve", FIRST).andExpect(status().isConflict());
        assertEquals("待审批", state());
        assertEquals(0, syncs());
    }

    @Test
    void rejectsOnlyCurrentTaskAndClosesLaterTasks() throws Exception {
        act("approver01", "reject", FIRST.replace("同意", "  ")).andExpect(status().isBadRequest());
        act("classroom01", "reject", FIRST).andExpect(status().isForbidden());
        String body = FIRST.replace("同意", "资料不全");
        act("approver01", "reject", body).andExpect(status().isNoContent());
        act("approver01", "reject", body).andExpect(status().isConflict());
        assertEquals("已驳回", state());
        assertEquals("资料不全", db.queryForObject(
                "SELECT opinion FROM m2_approval_task WHERE id=911 AND status='已驳回' AND operator_id=103", String.class));
        assertEquals("已关闭", db.queryForObject("SELECT status FROM m2_approval_task WHERE id=912", String.class));
        assertEquals(0, syncs());
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM m2_event_outbox WHERE application_id=901", Integer.class));
    }

    @Test
    void rejectionQueuesCleanupIfOccupancyIsUncertain() throws Exception {
        db.update("UPDATE m2_classroom_application SET resource_status='同步失败' WHERE id=901");
        act("approver01", "reject", FIRST.replace("同意", "时段不合适")).andExpect(status().isNoContent());
        assertEquals("释放", db.queryForObject("SELECT desired_state FROM m2_resource_sync WHERE application_id=901", String.class));
    }

    private static final String CANCEL = "{\"version\":0,\"reason\":\"会议取消\"}";

    @Test
    void cancelsPendingOnlyOnceAndRejectsStaleApproval() throws Exception {
        act("teacher01", "cancel", CANCEL.replace("会议取消", "  ")).andExpect(status().isBadRequest());
        act("student01", "cancel", CANCEL).andExpect(status().isForbidden());
        act("teacher01", "cancel", CANCEL.replace(":0", ":1")).andExpect(status().isConflict());
        act("teacher01", "cancel", CANCEL).andExpect(status().isNoContent());
        act("teacher01", "cancel", CANCEL).andExpect(status().isConflict());
        act("approver01", "approve", FIRST).andExpect(status().isConflict());
        assertEquals("已撤销", state());
        assertEquals(0, syncs());
        assertEquals(2, db.queryForObject(
                "SELECT COUNT(*) FROM m2_approval_task WHERE application_id=901 AND status='已关闭'", Integer.class));
        assertEquals("会议取消", db.queryForObject(
                "SELECT detail FROM m2_application_log WHERE application_id=901 AND operator_id=102", String.class));
    }

    @Test
    void supersedesOccupancyWhenCancelledDuringConfirmation() throws Exception {
        act("approver01", "approve", FIRST).andExpect(status().isNoContent());
        act("classroom01", "approve", FIRST.replace("911", "912").replace(":0", ":1"))
                .andExpect(status().isNoContent());
        act("teacher01", "cancel", CANCEL.replace(":0", ":2")).andExpect(status().isNoContent());
        assertEquals(2, syncs());
        assertEquals("已过时", db.queryForObject(
                "SELECT status FROM m2_resource_sync WHERE application_id=901 AND desired_state='占用'", String.class));
        assertEquals(2L, db.queryForObject(
                "SELECT resource_revision FROM m2_resource_sync WHERE application_id=901 AND desired_state='释放'", Long.class));
        assertEquals("释放处理中", db.queryForObject(
                "SELECT resource_status FROM m2_classroom_application WHERE id=901", String.class));
    }

    @Test
    void approvedCancellationStopsAtStartTime() throws Exception {
        db.update("""
                UPDATE m2_classroom_application SET status='已批准',current_step_no=NULL,approved_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),
                  created_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())-INTERVAL 1 DAY,deadline_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),start_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),resource_status='已占用' WHERE id=901
                """);
        act("teacher01", "cancel", CANCEL).andExpect(status().isConflict());
        assertEquals("已批准", state());
        db.update("UPDATE m2_classroom_application SET start_at=TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 1 DAY WHERE id=901");
        act("teacher01", "cancel", CANCEL).andExpect(status().isNoContent());
        assertEquals("已撤销", state());
        assertEquals(1, syncs());
    }
}
