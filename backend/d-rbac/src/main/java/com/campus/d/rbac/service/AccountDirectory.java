package com.campus.d.rbac.service;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.domain.RoleAssignment;
import com.campus.d.rbac.mapper.RoleMapper;
import com.campus.d.rbac.mapper.UserMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountDirectory {
    private final UserMapper users;
    private final RoleMapper roles;

    public AccountDirectory(UserMapper users, RoleMapper roles) {
        this.users = users;
        this.roles = roles;
    }

    public record Account(long id, String name, String email, Long departmentId) {}

    // 即使还没有预约记录，也能按学生串行化跨房间的并发申请。
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForReservation(long id) {
        if (users.lockId(id) == null) {
            throw ApiException.forbidden();
        }
    }

    public Account find(long id) {
        var user = users.findById(id);
        return user == null ? null : new Account(id, user.getRealName(), user.getEmail(), user.getDepartmentId());
    }

    public List<Account> withRole(String roleCode) {
        var result = new java.util.ArrayList<Account>();
        for (int offset = 0; ; offset += 100) {
            var batch = users.search(null, roleCode, null, offset, 100);
            for (var user : batch) {
                result.add(new Account(user.getId(), user.getRealName(), user.getEmail(), user.getDepartmentId()));
            }
            if (batch.size() < 100) {
                return result;
            }
        }
    }

    public List<RoleAssignment> roles(long id) {
        return roles.findAssignmentsByUserId(id);
    }
}
