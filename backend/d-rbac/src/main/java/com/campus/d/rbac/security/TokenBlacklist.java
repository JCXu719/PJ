package com.campus.d.rbac.security;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 单实例进程内的令牌撤销表。多实例部署前需改为共享存储。
 */
@Component
public class TokenBlacklist {

    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public void revoke(String token, Instant expiresAt) {
        if (expiresAt.isAfter(Instant.now())) {
            revoked.put(token, expiresAt);
        }
    }

    public boolean isRevoked(String token) {
        Instant expiresAt = revoked.get(token);
        if (expiresAt == null) {
            return false;
        }
        if (expiresAt.isBefore(Instant.now())) {
            revoked.remove(token);
            return false;
        }
        return true;
    }
}
