package com.campus.d.space.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.campus.common.exception.ApiException;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

class RbacClientTest {

    private static final String BASE = "http://127.0.0.1:8181";
    private MockRestServiceServer server;
    private RbacClient client;

    @BeforeEach
    void setUp() {
        var builder = RbacClient.builder(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RbacClient(builder.build());
    }

    @Test
    void readsNestedProfileAndBareDepartmentArrayWithoutForwardingTokenToPublicEndpoint() {
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andExpect(header("Authorization", "Bearer test"))
                .andRespond(withSuccess("""
                        {"id":7,"department":{"departmentId":2,"departmentCode":"CS","departmentName":"计算机"},
                         "roles":[{"roleCode":"CLASSROOM_ADMIN","roleName":"教室管理员","scopeType":"ROOM","scopeRefId":9},
                                  {"roleCode":"STUDENT","roleName":"学生","scopeType":"GLOBAL","scopeRefId":null}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/api/v1/departments")).andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("""
                        [{"departmentId":2,"departmentCode":"CS","departmentName":"计算机"}]
                        """, MediaType.APPLICATION_JSON));

        var viewer = client.me("Bearer test");
        assertThat(viewer.id()).isEqualTo(7L);
        assertThat(viewer.departmentId()).isEqualTo(2L);
        assertThat(viewer.roles()).containsExactly(new RbacClient.Role("CLASSROOM_ADMIN", "ROOM", 9L),
                new RbacClient.Role("STUDENT", "GLOBAL", null));
        assertThat(client.departments()).containsEntry(2L, "计算机");
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org:8080", "http://127.0.0.1:80@example.org",
            "http://127.0.0.1:8080/path", "http://127.0.0.1:65536"})
    void rejectsNonLocalOrInvalidBaseUrl(String base) {
        assertThatThrownBy(() -> new RbacClient(base)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "[]", "{\"id\":1,\"department\":null,\"roles\":["
            + "{\"roleCode\":\"SUPER_ADMIN\",\"scopeType\":\"GLOBAL\",\"scopeRefId\":3}]}",
            "{\"id\":1,\"department\":null,\"roles\":["
            + "{\"roleCode\":\"CLASSROOM_ADMIN\",\"scopeType\":\"ROOM\",\"scopeRefId\":1.5}]}"})
    void malformedProfilesFailClosed(String body) {
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.me("Bearer test")).isInstanceOf(ApiException.class)
                .hasMessage("没有访问该资源的权限");
        server.verify();
    }

    @Test
    void rejectsRedirectAndTimeoutAndWrappedDirectory() {
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andRespond(withStatus(HttpStatus.FOUND)
                .header("Location", "https://example.org"));
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andRespond(withException(new SocketTimeoutException()));
        server.expect(requestTo(BASE + "/api/v1/departments"))
                .andRespond(withSuccess("{\"items\":[]}", MediaType.APPLICATION_JSON));
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> client.me("Bearer test")).isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("RBAC_UNAVAILABLE");
                assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            });
        }
        assertThatThrownBy(client::departments).isInstanceOf(ApiException.class);
        server.verify();
    }

    @Test
    void preservesRevocationCodeWithoutExposingUpstreamMessage() {
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"code":"AUTH_TOKEN_REVOKED","message":"private upstream detail"}
                        """));
        assertThatThrownBy(() -> client.me("Bearer test")).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo("AUTH_TOKEN_REVOKED");
            assertThat(ex.getMessage()).doesNotContain("private upstream detail");
        });
        server.verify();
    }

    @Test
    void rejectsMissingOrRejectedToken() {
        assertThatThrownBy(() -> client.me(null)).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getCode()).isEqualTo("AUTH_TOKEN_MISSING"));
        server.expect(requestTo(BASE + "/api/v1/auth/me")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> client.me("Bearer test")).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        server.verify();
    }
}
