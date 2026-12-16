package com.campus.d.notifyaudit;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import java.util.List;
import java.util.Objects;

public record AdminScope(boolean global, List<Long> rooms, List<Long> departments) {
    public static AdminScope of(CurrentUser user) {
        var roles = user.roles().stream()
                .filter(role -> List.of("OPERATION_ADMIN", "SUPER_ADMIN").contains(role.getRoleCode()))
                .toList();
        if (roles.isEmpty()) {
            throw ApiException.forbidden();
        }
        return new AdminScope(roles.stream().anyMatch(role -> "GLOBAL".equals(role.getScopeType())),
                roles.stream().filter(role -> "ROOM".equals(role.getScopeType()))
                        .map(role -> role.getScopeRefId()).filter(Objects::nonNull).distinct().toList(),
                roles.stream().filter(role -> "DEPARTMENT".equals(role.getScopeType()))
                        .map(role -> role.getScopeRefId()).filter(Objects::nonNull).distinct().toList());
    }

    public boolean includes(Long room, Long department) {
        return global || (room != null && rooms.contains(room)) || (department != null && departments.contains(department));
    }
}
