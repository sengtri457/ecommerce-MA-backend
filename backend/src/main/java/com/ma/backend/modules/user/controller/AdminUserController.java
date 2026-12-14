package com.ma.backend.modules.user.controller;

import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.user.dto.request.AdminUserFilterRequest;
import com.ma.backend.modules.user.dto.request.AdminUserRoleUpdateRequest;
import com.ma.backend.modules.user.dto.request.AdminUserStatusUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final UserService userService;

    @GetMapping
    public ResponseEntity<PaginationResponse<List<UserResponse>>> getAdminUsers(
            @Valid @ModelAttribute AdminUserFilterRequest filter,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.pagination(
                        "Users retrieved successfully",
                        userService.getAdminUsers(filter, pageable)
                )
        );
    }

    @GetMapping("/{userId}")
    public ResponseEntity<SuccessResponse<UserResponse>> getUserById(
            @PathVariable UUID userId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "User retrieved successfully",
                        userService.getUserById(userId)
                )
        );
    }

    @PatchMapping("/{userId}/role")
    public ResponseEntity<SuccessResponse<UserResponse>> updateUserRole(
            @PathVariable UUID userId,
            @Valid @RequestBody AdminUserRoleUpdateRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "User role updated successfully",
                        userService.updateUserRole(userId, request)
                )
        );
    }

    @PatchMapping("/{userId}/status")
    public ResponseEntity<SuccessResponse<UserResponse>> updateUserStatus(
            @PathVariable UUID userId,
            @Valid @RequestBody AdminUserStatusUpdateRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "User status updated successfully",
                        userService.updateUserStatus(userId, request)
                )
        );
    }
}
