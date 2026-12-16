package com.campus.d.space.client;

import com.campus.common.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RbacClient {

    public record Role(String roleCode, String scopeType, Long scopeRefId) {
    }

    public record Viewer(long id, Long departmentId, List<Role> roles) {
    }

    private final RestClient client;

    @Autowired
    public RbacClient(@Value("${d-space.rbac.base-url:http://127.0.0.1:${server.port:8080}}") String baseUrl) {
        this(builder(baseUrl).build());
    }

    RbacClient(RestClient client) {
        this.client = client;
    }

    static RestClient.Builder builder(String baseUrl) {
        if (!baseUrl.matches("http://127[.]0[.]0[.]1:[1-9][0-9]{0,4}")
                || Integer.parseInt(baseUrl.substring(baseUrl.lastIndexOf(':') + 1)) > 65535) {
            throw new IllegalArgumentException("D-Space RBAC 地址必须使用本机回环地址及有效端口");
        }
        var factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setProxy(Proxy.NO_PROXY);
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(3000);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory);
    }

    public Viewer me(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            throw ApiException.unauthorized("AUTH_TOKEN_MISSING", "未提供登录凭证");
        }
        if (!authorization.matches("Bearer [A-Za-z0-9._-]+")) {
            throw ApiException.unauthorized("AUTH_TOKEN_INVALID", "登录凭证无效或已过期");
        }
        JsonNode profile = get("/api/v1/auth/me", authorization);
        long id = positiveId(profile.path("id"));
        JsonNode department = profile.path("department");
        Long departmentId = department.isNull() ? null : positiveId(department.path("departmentId"));
        if (!profile.path("roles").isArray()) {
            throw ApiException.forbidden();
        }
        List<Role> roles = new ArrayList<>();
        for (JsonNode role : profile.get("roles")) {
            String type = text(role, "scopeType");
            JsonNode ref = role.path("scopeRefId");
            Long scopeId = switch (type) {
                case "GLOBAL" -> {
                    if (!ref.isNull()) {
                        throw ApiException.forbidden();
                    }
                    yield null;
                }
                case "ROOM", "DEPARTMENT" -> positiveId(ref);
                default -> throw ApiException.forbidden();
            };
            roles.add(new Role(text(role, "roleCode"), type, scopeId));
        }
        return new Viewer(id, departmentId, List.copyOf(roles));
    }

    public Map<Long, String> departments() {
        JsonNode departments = get("/api/v1/departments", null);
        if (!departments.isArray()) {
            throw ApiException.forbidden();
        }
        Map<Long, String> names = new HashMap<>();
        for (JsonNode department : departments) {
            long id = positiveId(department.path("departmentId"));
            text(department, "departmentCode");
            if (names.put(id, text(department, "departmentName")) != null) {
                throw ApiException.forbidden();
            }
        }
        return Map.copyOf(names);
    }

    private JsonNode get(String path, String authorization) {
        var request = client.get().uri(path);
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        try {
            JsonNode body = request.retrieve()
                    .onStatus(status -> status.value() != 200 && status.value() != 401, (req, response) -> {
                        if (response.getStatusCode().value() == 403) {
                            throw ApiException.forbidden();
                        }
                        throw unavailable();
                    })
                    .body(JsonNode.class);
            if (body == null) {
                throw ApiException.forbidden();
            }
            return body;
        } catch (HttpClientErrorException.Unauthorized ex) {
            if (authorization == null) {
                throw ApiException.forbidden();
            }
            throw tokenError(ex);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RBAC_UNAVAILABLE", "身份与院系服务暂不可用");
    }

    private static ApiException tokenError(HttpClientErrorException.Unauthorized error) {
        // 只识别契约中的凭证错误，不转发上游错误正文。
        try {
            JsonNode body = error.getResponseBodyAs(JsonNode.class);
            if (body != null) {
                String code = body.path("code").textValue();
                if ("AUTH_TOKEN_REVOKED".equals(code)) {
                    return ApiException.unauthorized(code, "登录凭证已失效，请重新登录");
                }
                if ("AUTH_TOKEN_MISSING".equals(code)) {
                    return ApiException.unauthorized(code, "未提供登录凭证");
                }
            }
        } catch (RestClientException ignored) {
            // 无法解析的 401 仍按凭证无效处理。
        }
        return ApiException.unauthorized("AUTH_TOKEN_INVALID", "登录凭证无效或已过期");
    }

    private static long positiveId(JsonNode value) {
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw ApiException.forbidden();
        }
        return value.longValue();
    }

    private static String text(JsonNode node, String field) {
        String value = node.path(field).textValue();
        if (value == null || value.isBlank()) {
            throw ApiException.forbidden();
        }
        return value;
    }
}
