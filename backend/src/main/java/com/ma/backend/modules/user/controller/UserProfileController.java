package com.ma.backend.modules.user.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.user.dto.request.UserProfileUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserService userService;

    @GetMapping
    public ResponseEntity<SuccessResponse<UserResponse>> getCurrentUserProfile() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "User profile retrieved successfully",
                        userService.getCurrentUserProfile()
                )
        );
    }

    @PutMapping
    public ResponseEntity<SuccessResponse<UserResponse>> updateCurrentUserProfile(
            @Valid @RequestBody UserProfileUpdateRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "User profile updated successfully",
                        userService.updateCurrentUserProfile(request)
                )
        );
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteCurrentUserAccount() {
        userService.deleteCurrentUserAccount();
        return ResponseEntity.noContent().build();
    }
}
