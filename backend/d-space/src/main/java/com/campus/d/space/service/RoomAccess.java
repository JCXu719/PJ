package com.campus.d.space.service;

import com.campus.common.exception.ApiException;
import com.campus.d.space.client.RbacClient;
import com.campus.d.space.domain.ResourceStatus;
import com.campus.d.space.domain.Room;
import com.campus.d.space.domain.ViewMode;
import com.campus.d.space.mapper.RoomScope;
import java.util.HashSet;
import java.util.Set;

final class RoomAccess {

    private RoomAccess() {
    }

    static RoomScope scope(RbacClient.Viewer viewer, ViewMode mode) {
        Set<Long> ids = new HashSet<>();
        for (var role : viewer.roles()) {
            boolean global = "GLOBAL".equals(role.scopeType()) && role.scopeRefId() == null;
            if (mode == ViewMode.PUBLIC && global && "STUDENT".equals(role.roleCode())) {
                // 院系仅取自 /auth/me。RBAC 仍允许本人修改院系，院系可信性待联合验收。
                return new RoomScope(RoomScope.Kind.PUBLIC, viewer.departmentId(), Set.of());
            }
            if (mode == ViewMode.ADMIN) {
                if (global && ("SUPER_ADMIN".equals(role.roleCode()) || "OPERATION_ADMIN".equals(role.roleCode()))) {
                    return new RoomScope(RoomScope.Kind.ALL, null, Set.of());
                }
                if ("CLASSROOM_ADMIN".equals(role.roleCode()) && "ROOM".equals(role.scopeType())
                        && role.scopeRefId() != null && role.scopeRefId() > 0) {
                    ids.add(role.scopeRefId());
                }
            }
        }
        if (ids.isEmpty()) {
            throw ApiException.forbidden();
        }
        return new RoomScope(RoomScope.Kind.ROOM_IDS, null, ids);
    }

    static RoomScope statusScope(RbacClient.Viewer viewer, ResourceStatus target) {
        RoomScope scope = scope(viewer, ViewMode.ADMIN);
        // 暂行规则：ROOM 授权仅能停用和恢复，注销（包括重复注销）需要 GLOBAL。
        if (target == ResourceStatus.RETIRED && scope.kind() != RoomScope.Kind.ALL) {
            throw ApiException.forbidden();
        }
        return scope;
    }

    static boolean canRead(RoomScope scope, Room room) {
        return switch (scope.kind()) {
            case PUBLIC -> room.getStatus() == ResourceStatus.NORMAL
                    && (room.getDepartmentId() == null || room.getDepartmentId().equals(scope.departmentId()));
            case ROOM_IDS -> scope.roomIds().contains(room.getId());
            case ALL -> true;
        };
    }
}
