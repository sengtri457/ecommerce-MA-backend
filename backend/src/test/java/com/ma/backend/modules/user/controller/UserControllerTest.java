package com.ma.backend.modules.user.controller;

import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.user.dto.request.AdminUserFilterRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserService userService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new UserProfileController(userService),
                        new AdminUserController(userService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    void adminControllerRequiresAdminRoleAnnotation() {
        PreAuthorize annotation = AdminUserController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(annotation);
        assertEquals("hasRole('ADMIN')", annotation.value());
    }

    @Test
    void getCurrentUserProfileReturnsOk() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse response = UserResponse.builder()
                .id(userId)
                .email("customer@test.com")
                .role(Role.ROLE_CUSTOMER)
                .active(true)
                .build();

        when(userService.getCurrentUserProfile()).thenReturn(response);

        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.payload.id").value(userId.toString()))
                .andExpect(jsonPath("$.payload.role").value("ROLE_CUSTOMER"));
    }

    @Test
    void getCurrentUserProfileReturns401WhenUnauthorized() throws Exception {
        when(userService.getCurrentUserProfile())
                .thenThrow(new UnauthorizedException("Authentication is required"));

        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.statusCode").value(401))
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void updateCurrentUserProfileValidatesInputAndReturnsOk() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse response = UserResponse.builder()
                .id(userId)
                .fullName("Dara Sok")
                .role(Role.ROLE_CUSTOMER)
                .active(true)
                .build();

        when(userService.updateCurrentUserProfile(any())).thenReturn(response);

        mockMvc.perform(put("/api/v1/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Dara Sok\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.fullName").value("Dara Sok"));

        String tooLongName = "a".repeat(121);
        mockMvc.perform(put("/api/v1/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"" + tooLongName + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void adminEndpointsUpdateRoleAndStatusAndValidateBody() throws Exception {
        UUID targetId = UUID.randomUUID();
        UserResponse updated = UserResponse.builder()
                .id(targetId)
                .role(Role.ROLE_STAFF)
                .active(false)
                .build();

        when(userService.updateUserRole(eq(targetId), any())).thenReturn(updated);
        when(userService.updateUserStatus(eq(targetId), any())).thenReturn(updated);

        mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", targetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROLE_STAFF\",\"reason\":\"Ops team\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.role").value("ROLE_STAFF"));

        mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", targetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/admin/users/{userId}/status", targetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false,\"reason\":\"Suspended\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.active").value(false));

        mockMvc.perform(patch("/api/v1/admin/users/{userId}/status", targetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminListUsersReturnsPaginatedUsers() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = UserResponse.builder()
                .id(userId)
                .email("buyer@test.com")
                .role(Role.ROLE_CUSTOMER)
                .active(true)
                .build();

        when(userService.getAdminUsers(any(), any()))
                .thenReturn(new PageImpl<>(java.util.List.of(user), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/v1/admin/users").param("searchTerm", "buyer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].email").value("buyer@test.com"));
    }

    @Test
    void adminListUsersSupportsAuthProviderFilterAndReturnsProviderFields() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = UserResponse.builder()
                .id(userId)
                .email("google.buyer@gmail.com")
                .role(Role.ROLE_CUSTOMER)
                .authProvider(AuthProvider.GOOGLE)
                .linkedProviders(List.of("GOOGLE"))
                .active(true)
                .build();

        when(userService.getAdminUsers(any(), any()))
                .thenReturn(new PageImpl<>(List.of(user), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/v1/admin/users").param("authProvider", "GOOGLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload[0].authProvider").value("GOOGLE"))
                .andExpect(jsonPath("$.payload[0].linkedProviders[0]").value("GOOGLE"));

        ArgumentCaptor<AdminUserFilterRequest> filterCaptor =
                ArgumentCaptor.forClass(AdminUserFilterRequest.class);
        verify(userService).getAdminUsers(filterCaptor.capture(), any());
        assertEquals(AuthProvider.GOOGLE, filterCaptor.getValue().getAuthProvider());
    }
}
