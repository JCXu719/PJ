package com.campus.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campus.d.rbac.dto.LoginRequest;
import com.campus.d.rbac.service.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
@Import(ClassroomEligibilityIntegrationTest.SubmissionProbe.class)
class ClassroomEligibilityIntegrationTest {
    private static final String PATH = "/api/v1/classroom-applications";

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;

    // M2-003 落地后替换为真实提交断言。这里只观察请求是否通过安全过滤链。
    @RestController
    static class SubmissionProbe {
        @PostMapping(PATH)
        @ResponseStatus(HttpStatus.NO_CONTENT)
        void submit() {}
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post(PATH)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_MISSING"));
    }

    @Test
    void rejectsForgedTeacherIdentity() throws Exception {
        mvc.perform(post(PATH).header("Authorization", bearer("student01"))
                        .param("roleCode", "TEACHER").param("applicantId", "102").param("departmentId", "2"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
    }

    @Test
    void acceptsTeacherAndRejectsRevokedToken() throws Exception {
        String bearer = bearer("teacher01");
        mvc.perform(post(PATH).header("Authorization", bearer)).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer)).andExpect(status().isNoContent());
        mvc.perform(post(PATH).header("Authorization", bearer)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REVOKED"));
    }

    private String bearer(String username) {
        return "Bearer " + authService.login(new LoginRequest(username, "Demo@123")).accessToken();
    }
}
