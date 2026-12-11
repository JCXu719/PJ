package com.campus.d.rbac.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 8, max = 64, message = "密码长度必须为 8-64 个字符")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).*$", message = "密码必须同时包含字母和数字")
        String newPassword) {
}
