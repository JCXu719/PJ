package com.campus.d.rbac.mapper;

import com.campus.d.rbac.domain.UserAccount;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper {

    @Select("SELECT id FROM sys_user WHERE id = #{id} FOR UPDATE")
    Long lockId(@Param("id") Long id);

    UserAccount findById(@Param("id") Long id);

    UserAccount findByUsername(@Param("username") String username);

    long countByUsername(@Param("username") String username);

    long countByUserNo(@Param("userNo") String userNo);

    List<UserAccount> search(
            @Param("keyword") String keyword,
            @Param("roleCode") String roleCode,
            @Param("departmentId") Long departmentId,
            @Param("offset") int offset,
            @Param("size") int size);

    long count(
            @Param("keyword") String keyword,
            @Param("roleCode") String roleCode,
            @Param("departmentId") Long departmentId);

    int insert(UserAccount user);

    int updateProfile(
            @Param("id") Long id,
            @Param("realName") String realName,
            @Param("phone") String phone,
            @Param("email") String email,
            @Param("departmentId") Long departmentId);

    int updatePassword(@Param("id") Long id, @Param("passwordHash") String passwordHash);

    int deleteById(@Param("id") Long id);
}
