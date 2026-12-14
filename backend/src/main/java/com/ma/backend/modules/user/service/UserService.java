package com.ma.backend.modules.user.service;

import com.ma.backend.modules.user.dto.request.AdminUserFilterRequest;
import com.ma.backend.modules.user.dto.request.AdminUserRoleUpdateRequest;
import com.ma.backend.modules.user.dto.request.AdminUserStatusUpdateRequest;
import com.ma.backend.modules.user.dto.request.UserProfileUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface UserService {

    UserResponse getCurrentUserProfile();

    UserResponse updateCurrentUserProfile(UserProfileUpdateRequest request);

    Page<UserResponse> getAdminUsers(AdminUserFilterRequest filter, Pageable pageable);

    UserResponse getUserById(UUID userId);

    UserResponse updateUserRole(UUID targetUserId, AdminUserRoleUpdateRequest request);

    UserResponse updateUserStatus(UUID targetUserId, AdminUserStatusUpdateRequest request);
}
