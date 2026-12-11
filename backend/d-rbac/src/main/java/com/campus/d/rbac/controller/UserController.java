package com.campus.d.rbac.controller;

import com.campus.common.api.PageResponse;
import com.campus.common.exception.ApiException;
import com.campus.d.rbac.dto.AssignRolesRequest;
import com.campus.d.rbac.dto.ChangePasswordRequest;
import com.campus.d.rbac.dto.UpdateUserRequest;
import com.campus.d.rbac.dto.UserListItem;
import com.campus.d.rbac.dto.UserProfileResponse;
import com.campus.d.rbac.dto.UserRolesResponse;
import com.campus.d.rbac.security.CurrentUser;
import com.campus.d.rbac.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public PageResponse<UserListItem> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String roleCode,
            @RequestParam(required = false) Long departmentId) {
        if (page < 1) {
            throw ApiException.validation("page", "页码必须大于 0");
        }
        if (size < 1 || size > 100) {
            throw ApiException.validation("size", "每页数量必须在 1-100 之间");
        }
        return userService.list(CurrentUser.get(), page, size, keyword, roleCode, departmentId);
    }

    @GetMapping("/{userId}")
    public UserProfileResponse get(@PathVariable Long userId) {
        return userService.get(CurrentUser.get(), userId);
    }

    @PutMapping("/{userId}")
    public UserProfileResponse update(@PathVariable Long userId, @Valid @RequestBody UpdateUserRequest request) {
        return userService.update(CurrentUser.get(), userId, request);
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long userId) {
        userService.delete(CurrentUser.get(), userId);
    }

    @PutMapping("/{userId}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@PathVariable Long userId, @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(CurrentUser.get(), userId, request);
    }

    @GetMapping("/{userId}/roles")
    public UserRolesResponse getRoles(@PathVariable Long userId) {
        return userService.getRoles(CurrentUser.get(), userId);
    }

    @PutMapping("/{userId}/roles")
    public UserRolesResponse assignRoles(@PathVariable Long userId, @Valid @RequestBody AssignRolesRequest request) {
        return userService.assignRoles(CurrentUser.get(), userId, request);
    }
}
