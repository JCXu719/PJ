package com.campus.d.rbac.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(min = 4, max = 50, message = "用户名长度必须为 4-50 个字符")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 8, max = 64, message = "密码长度必须为 8-64 个字符")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).*$", message = "密码必须同时包含字母和数字")
        String password,

        @NotBlank(message = "学号/工号不能为空")
        @Size(max = 30, message = "学号/工号长度不能超过 30 个字符")
        String userNo,

        @NotBlank(message = "姓名不能为空")
        @Size(max = 50, message = "姓名长度不能超过 50 个字符")
        String realName,

        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
        String phone,

        @NotBlank(message = "邮箱不能为空")
        @Email(message = "邮箱格式不正确")
        @Size(max = 100, message = "邮箱长度不能超过 100 个字符")
        String email,

        @Positive(message = "院系编号不正确")
        Long departmentId,

        @NotBlank(message = "注册身份不能为空")
        @Pattern(regexp = "^(STUDENT|TEACHER|MAINTENANCE_WORKER)$",
                message = "注册身份只能是学生、教师或维修人员")
        String userType) {
}
