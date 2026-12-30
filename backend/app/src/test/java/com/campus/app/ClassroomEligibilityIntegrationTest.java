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
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "M2_TEST_DEMO_DB", matches = "true")
class ClassroomEligibilityIntegrationTest {
    private static final String PATH = "/api/v1/classroom-applications";

    @Autowired MockMvc mvc;
    @Autowired AuthService authService;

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
    @org.springframework.test.annotation.DirtiesContext
    void acceptsTeacherAndRejectsRevokedToken() throws Exception {
        String bearer = bearer("teacher01");
        mvc.perform(post(PATH).header("Authorization", bearer).contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer)).andExpect(status().isNoContent());
        mvc.perform(post(PATH).header("Authorization", bearer)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REVOKED"));
    }

    private String bearer(String username) {
        return "Bearer " + authService.login(new LoginRequest(username, "Demo@123")).accessToken();
    }
}
