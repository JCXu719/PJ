package com.campus.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
import com.campus.m2.EventDelivery;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class M2RuleIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired EventDelivery delivery;
    private static final String URL = "/api/v1/approval-rules";
    private static final String INPUT = """
            {"code":"event-test","name":"全局链","timeoutMinutes":60,"version":0,
             "steps":[{"name":"院系初审","role":"DEPARTMENT_APPROVER"},{"name":"教室复审","role":"CLASSROOM_ADMIN"}]}
            """;

    private String login(String name) {
        return "Bearer " + auth.login(new LoginRequest(name, "Demo@123")).accessToken();
    }

    @Test
    void protectsAllWritesAndChecksVersions() throws Exception {
        String teacher = login("teacher01");
        String ops = login("ops01");
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", teacher)).andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", teacher).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", ops).contentType("application/json").content(INPUT))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.enabled").value(false));
        long id = db.queryForObject("SELECT id FROM m2_approval_rule WHERE rule_code='event-test'", Long.class);
        String path = URL + "/" + id + "/status";
        var enable = put(path).header("Authorization", ops).contentType("application/json")
                .content("{\"enabled\":true,\"version\":0}");
        mvc.perform(enable).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(enable).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_RULE_CHANGED"));
        mvc.perform(get(URL).header("Authorization", login("admin01")).param("size", "1"))
                .andExpect(jsonPath("$.items[0].steps[1].role").value("CLASSROOM_ADMIN"))
                .andExpect(jsonPath("$.items[0].enabled").value(true));
        mvc.perform(put(path).header("Authorization", ops).contentType("application/json")
                        .content("{\"enabled\":false,\"version\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        delivery.deliver();
        // Simulate losing the acknowledgement after D has committed the write.
        db.update("""
                UPDATE m2_event_outbox SET status='投递中',lease_until=UTC_TIMESTAMP()
                WHERE event_type='审批规则修改' AND status='已接收'
                """);
        delivery.deliver();
        assertEquals(3, db.queryForObject("""
                SELECT COUNT(*) FROM d_audit_log WHERE source_module='M2'
                AND business_type='APPROVAL_RULE' AND operator_id=105
                """, Integer.class));
        assertEquals(3, db.queryForObject("""
                SELECT COUNT(*) FROM m2_event_outbox WHERE application_id IS NULL AND event_type='审批规则修改'
                AND status='已接收' AND retry_count=2 AND JSON_EXTRACT(payload,'$.operatorId')=105
                """, Integer.class));
    }

    @Test
    void keepsSubmittedSnapshotAndRejectsMissingGlobalApprover() throws Exception {
        db.update("""
                INSERT INTO m2_approval_rule(id,rule_code,rule_name,approval_timeout_minutes,created_at,updated_at)
                VALUES(901,'event-test','测试',60,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_classroom_application(id,application_no,applicant_id,department_id,room_id,
                  organization_name,purpose,participant_count,start_at,end_at,current_step_no,rule_id,rule_version,
                  deadline_at,request_id,request_hash,created_at,updated_at)
                VALUES(901,'A901',102,7,9,'测试','会议',5,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 2 DAY,TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 3 DAY,1,901,1,
                  TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP())+INTERVAL 1 DAY,'req901','test',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        db.update("""
                INSERT INTO m2_approval_task(application_id,step_no,step_name,approver_role_id,scope_type,
                  scope_ref_id,status,activated_at,created_at,updated_at)
                VALUES(901,1,'院系',3,'院系',7,'待处理',TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()),TIMESTAMPADD(HOUR,8,UTC_TIMESTAMP()))
                """);
        String ops = login("ops01");
        mvc.perform(put(URL + "/901").header("Authorization", ops).contentType("application/json").content(INPUT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.steps[0].name").value("院系初审"));
        assertEquals("院系", db.queryForObject("SELECT step_name FROM m2_approval_task WHERE application_id=901", String.class));
        db.update("UPDATE sys_user_role SET scope_type='DEPARTMENT',scope_ref_id=7 WHERE role_id=3");
        mvc.perform(put(URL + "/901/status").header("Authorization", ops).contentType("application/json")
                        .content("{\"enabled\":true,\"version\":1}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_NO_APPROVER"));
        assertEquals("停用", db.queryForObject("SELECT status FROM m2_approval_rule WHERE id=901", String.class));
    }

    @Test
    void rejectsInvalidAndDuplicateRules() throws Exception {
        String ops = login("ops01");
        mvc.perform(post(URL).header("Authorization", ops).contentType("application/json").content(INPUT.replace("60", "0")))
                .andExpect(status().isBadRequest());
        var create = post(URL).header("Authorization", ops).contentType("application/json").content(INPUT);
        mvc.perform(create).andExpect(status().isCreated());
        mvc.perform(create).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("M2_RULE_CODE_EXISTS"));
    }
}
