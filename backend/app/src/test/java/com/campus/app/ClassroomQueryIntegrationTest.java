package com.campus.app;

import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class ClassroomQueryIntegrationTest {
    private static final String URL = "/api/v1/classroom-applications";
    @Autowired org.apache.ibatis.session.SqlSession session;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired AuthService auth;

    private String login(String name) {
        return "Bearer " + auth.login(new LoginRequest(name, "Demo@123")).accessToken();
    }

    @Test
    void scopesBeforePagingAndHidesForeignDetails() throws Exception {
        db.update("""
                INSERT INTO m2_approval_rule(id,rule_code,rule_name,approval_timeout_minutes,created_at,updated_at)
                VALUES(801,'query-test','测试',60,NOW(),NOW())
                """);
        for (int id : new int[]{801, 802, 803}) {
            db.update("""
                    INSERT INTO m2_classroom_application(id,application_no,applicant_id,department_id,room_id,
                      organization_name,purpose,participant_count,start_at,end_at,current_step_no,rule_id,rule_version,
                      deadline_at,request_id,request_hash,created_at,updated_at)
                    VALUES(?,?,?,?,9,'测试','会议',5,'2030-01-02 10:00','2030-01-02 11:00',2,801,1,
                      '2030-01-02',?,'test','2030-01-01','2030-01-01')
                    """, id, "A" + id, id == 803 ? 999 : 102, id == 803 ? 8 : 7, "req" + id);
        }
        db.update("""
                INSERT INTO m2_approval_task(application_id,step_no,step_name,approver_role_id,scope_type,
                  scope_ref_id,status,operator_id,opinion,activated_at,acted_at,created_at,updated_at)
                VALUES(802,2,'教室',4,'教室',9,'待处理',NULL,NULL,NOW(),NULL,NOW(),NOW()),
                      (802,1,'院系',3,'院系',7,'已通过',103,'同意',NOW(),NOW(),NOW(),NOW())
                """);
        String user = login("teacher01");
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", login("student01"))).andExpect(status().isForbidden());
        mvc.perform(get(URL).header("Authorization", user).param("size", "0")).andExpect(status().isBadRequest());
        mvc.perform(get(URL).header("Authorization", user).param("size", "1").param("roomId", "9")
                        .param("status", "PENDING_APPROVAL").param("applicantId", "999"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].applicationId").value("802"))
                .andExpect(jsonPath("$.items[0].startAt").value("2030-01-02T10:00:00+08:00"));
        mvc.perform(get(URL).header("Authorization", user).param("size", "1").param("page", "2"))
                .andExpect(jsonPath("$.items[0].applicationId").value("801"));
        mvc.perform(get(URL).header("Authorization", user).param("from", "2030-01-02T03:00:00Z"))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(URL + "/802").header("Authorization", user))
                .andExpect(jsonPath("$.approvalTasks[0].opinion").value("同意"))
                .andExpect(jsonPath("$.approvalTasks[1].status").value("PENDING"));
        for (String id : new String[]{"803", "804"}) {
            mvc.perform(get(URL + "/" + id).header("Authorization", user))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("M2_APPLICATION_NOT_FOUND"));
        }
        db.update("UPDATE sys_user_role SET scope_type='ROOM', scope_ref_id=10 WHERE user_id=104 AND role_id=4");
        mvc.perform(get(URL).header("Authorization", login("classroom01")).param("view", "approval"))
                .andExpect(jsonPath("$.total").value(0));
        String reviewer = login("approver01");
        mvc.perform(get(URL).header("Authorization", reviewer).param("view", "approval"))
                .andExpect(jsonPath("$.total").value(3));
        db.update("UPDATE sys_user_role SET scope_type='DEPARTMENT', scope_ref_id=7 WHERE user_id=103 AND role_id=3");
        // MockMvc requests share this rollback transaction. Invalidate cached grants after direct JDBC writes.
        session.clearCache();
        mvc.perform(get(URL).header("Authorization", reviewer).param("view", "approval"))
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get(URL + "/803").header("Authorization", reviewer)).andExpect(status().isNotFound());
    }
}
