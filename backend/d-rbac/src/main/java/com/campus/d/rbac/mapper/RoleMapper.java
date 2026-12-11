package com.campus.d.rbac.mapper;

import com.campus.d.rbac.domain.Role;
import com.campus.d.rbac.domain.RoleAssignment;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RoleMapper {

    Role findByCode(@Param("roleCode") String roleCode);

    List<Role> findAll();

    List<RoleAssignment> findAssignmentsByUserId(@Param("userId") Long userId);

    List<RoleAssignment> findAssignmentsByUserIds(@Param("userIds") Collection<Long> userIds);

    int deleteAssignmentsByUserId(@Param("userId") Long userId);

    int insertAssignment(
            @Param("userId") Long userId,
            @Param("roleId") Long roleId,
            @Param("scopeType") String scopeType,
            @Param("scopeRefId") Long scopeRefId);
}
