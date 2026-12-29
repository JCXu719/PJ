package com.campus.m1;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.security.CurrentUser;
import java.util.HashSet;
import java.util.Set;

final class M1Access {

    record AdminScope(boolean global, Set<Long> roomIds, Set<Long> departmentIds) {
        // Store 约定 null 表示全局，空集合表示无匹配教室。
        Set<Long> allowedRoomIds(com.campus.d.space.service.RoomService rooms) {
            if (global) return null;
            if (departmentIds.isEmpty()) return roomIds;
            Set<Long> ids = new HashSet<>(roomIds);
            ids.addAll(rooms.getInternalRoomIdsForDepartments(departmentIds));
            return Set.copyOf(ids);
        }

        boolean allowsRoom(long roomId, Long roomDepartmentId) {
            if (global) {
                return true;
            }
            if (roomIds.contains(roomId)) {
                return true;
            }
            return roomDepartmentId != null && departmentIds.contains(roomDepartmentId);
        }
    }

    private M1Access() {
    }

    static void requireStudent(CurrentUser user) {
        if (user == null || !user.hasRole("STUDENT")) {
            throw ApiException.forbidden();
        }
    }

    static void requireSuperAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("SUPER_ADMIN")) {
            throw ApiException.forbidden();
        }
    }

    static AdminScope requireAdminScope(CurrentUser user) {
        if (user == null || user.roles() == null) {
            throw ApiException.forbidden();
        }
        Set<Long> roomIds = new HashSet<>();
        Set<Long> departmentIds = new HashSet<>();
        for (RoleAssignment role : user.roles()) {
            String code = role.getRoleCode();
            String scopeType = role.getScopeType();
            Long refId = role.getScopeRefId();
            if (("SUPER_ADMIN".equals(code) || "OPERATION_ADMIN".equals(code))
                    && ("GLOBAL".equals(scopeType) || scopeType == null)) {
                return new AdminScope(true, Set.of(), Set.of());
            }
            if ("CLASSROOM_ADMIN".equals(code)) {
                if ("GLOBAL".equals(scopeType)) {
                    return new AdminScope(true, Set.of(), Set.of());
                }
                if ("ROOM".equals(scopeType) && refId != null && refId > 0) {
                    roomIds.add(refId);
                } else if ("DEPARTMENT".equals(scopeType) && refId != null && refId > 0) {
                    departmentIds.add(refId);
                }
            }
        }
        if (roomIds.isEmpty() && departmentIds.isEmpty()) {
            throw ApiException.forbidden();
        }
        return new AdminScope(false, Set.copyOf(roomIds), Set.copyOf(departmentIds));
    }

    static boolean isAdmin(CurrentUser user) {
        if (user == null || user.roles() == null) {
            return false;
        }
        return user.hasRole("SUPER_ADMIN") || user.hasRole("OPERATION_ADMIN") || user.hasRole("CLASSROOM_ADMIN");
    }
}
