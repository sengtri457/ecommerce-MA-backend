package com.ma.backend.modules.user.service;

import com.ma.backend.modules.user.dto.request.AdminUserRoleUpdateRequest;
import com.ma.backend.modules.user.dto.request.AdminUserStatusUpdateRequest;
import com.ma.backend.modules.user.dto.request.UserProfileUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;

import java.util.UUID;

public interface UserService {

    UserResponse getCurrentUserProfile();

    UserResponse updateCurrentUserProfile(UserProfileUpdateRequest request);

    UserResponse getUserById(UUID userId);

    UserResponse updateUserRole(UUID targetUserId, AdminUserRoleUpdateRequest request);

    UserResponse updateUserStatus(UUID targetUserId, AdminUserStatusUpdateRequest request);
}
