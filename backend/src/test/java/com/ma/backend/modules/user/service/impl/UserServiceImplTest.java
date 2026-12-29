package com.ma.backend.modules.user.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.cart.repository.CartItemRepository;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.recommendation.repository.UserProductViewRepository;
import com.ma.backend.modules.user.client.SupabaseAuthAdminClient;
import com.ma.backend.modules.user.dto.request.AdminUserFilterRequest;
import com.ma.backend.modules.user.dto.request.AdminUserRoleUpdateRequest;
import com.ma.backend.modules.user.dto.request.AdminUserStatusUpdateRequest;
import com.ma.backend.modules.user.dto.request.UserProfileUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.mapper.UserMapper;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.wishlist.repository.WishlistRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private WishlistRepository wishlistRepository;

    @Mock
    private UserAddressRepository userAddressRepository;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private UserProductViewRepository userProductViewRepository;

    @Mock
    private RefundRequestRepository refundRequestRepository;

    @Mock
    private SupabaseAuthAdminClient supabaseAuthAdminClient;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        UserMapper userMapper = Mappers.getMapper(UserMapper.class);
        userService = new UserServiceImpl(
                userRepository,
                orderRepository,
                wishlistRepository,
                userAddressRepository,
                userMapper,
                currentUserService,
                cartItemRepository,
                userProductViewRepository,
                refundRequestRepository,
                supabaseAuthAdminClient
        );
    }

    @Test
    void deleteAccountRejectsStaffAndOpenOrdersOrRefunds() {
        UUID userId = UUID.randomUUID();
        when(currentUserService.getUserId()).thenReturn(userId);

        when(userRepository.findByIdForUpdate(userId))
                .thenReturn(Optional.of(createUser(userId, Role.ROLE_ADMIN, true)));
        assertThrows(BadRequestException.class, () -> userService.deleteCurrentUserAccount());

        when(userRepository.findByIdForUpdate(userId))
                .thenReturn(Optional.of(createUser(userId, Role.ROLE_CUSTOMER, true)));
        when(orderRepository.existsByCustomerIdAndStatusNotIn(ArgumentMatchers.eq(userId), any()))
                .thenReturn(true, false);
        assertThrows(ConflictException.class, () -> userService.deleteCurrentUserAccount());

        when(refundRequestRepository.existsByCustomerIdAndStatusIn(ArgumentMatchers.eq(userId), any()))
                .thenReturn(true);
        assertThrows(ConflictException.class, () -> userService.deleteCurrentUserAccount());

        verifyNoInteractions(supabaseAuthAdminClient);
    }

    @Test
    void getCurrentUserProfileReturnsActiveUserWithHeaderCounts() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, Role.ROLE_CUSTOMER, true);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(orderRepository.countByCustomerId(userId)).thenReturn(4L);
        when(wishlistRepository.countActiveByUserId(userId)).thenReturn(2L);
        when(userAddressRepository.countByUserId(userId)).thenReturn(3);

        UserResponse response = userService.getCurrentUserProfile();
        assertEquals(userId, response.getId());
        assertEquals(Role.ROLE_CUSTOMER, response.getRole());
        assertTrue(response.isActive());
        assertEquals(4L, response.getOrdersCount());
        assertEquals(2L, response.getWishlistCount());
        assertEquals(3L, response.getAddressesCount());
    }

    @Test
    void getCurrentUserProfileRejectsInactiveUser() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, Role.ROLE_CUSTOMER, false);

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(UnauthorizedException.class, () -> userService.getCurrentUserProfile());
    }

    @Test
    void updateCurrentUserProfileOnlyUpdatesSafeProfileFields() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, Role.ROLE_CUSTOMER, true);

        UserProfileUpdateRequest request = new UserProfileUpdateRequest();
        request.setFullName("  Sokha Chan  ");
        request.setPhoneNumber(" +85599111222 ");
        request.setAvatarUrl(" https://cdn.example.com/p.png ");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.updateCurrentUserProfile(request);
        assertEquals("Sokha Chan", response.getFullName());
        assertEquals("+85599111222", response.getPhoneNumber());
        assertEquals("https://cdn.example.com/p.png", response.getAvatarUrl());
        assertEquals(Role.ROLE_CUSTOMER, response.getRole());
        assertTrue(response.isActive());
        assertEquals("Member", response.getTier());
    }

    @Test
    void updateUserRoleUpdatesTargetAndBlocksSelfDemotion() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = createUser(targetId, Role.ROLE_CUSTOMER, true);

        AdminUserRoleUpdateRequest promoteRequest = new AdminUserRoleUpdateRequest();
        promoteRequest.setRole(Role.ROLE_COURIER);
        promoteRequest.setReason("Onboarded courier");

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findByIdForUpdate(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse updated = userService.updateUserRole(targetId, promoteRequest);
        assertEquals(Role.ROLE_COURIER, updated.getRole());
        verify(userRepository).findByIdForUpdate(targetId);

        AdminUserRoleUpdateRequest selfDemote = new AdminUserRoleUpdateRequest();
        selfDemote.setRole(Role.ROLE_CUSTOMER);
        assertThrows(BadRequestException.class, () -> userService.updateUserRole(adminId, selfDemote));
    }

    @Test
    void updateUserStatusDeactivatesTargetAndBlocksSelfDeactivation() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = createUser(targetId, Role.ROLE_CUSTOMER, true);

        AdminUserStatusUpdateRequest deactivateRequest = new AdminUserStatusUpdateRequest();
        deactivateRequest.setActive(false);
        deactivateRequest.setReason("Account suspension");

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findByIdForUpdate(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse updated = userService.updateUserStatus(targetId, deactivateRequest);
        assertFalse(updated.isActive());

        assertThrows(BadRequestException.class, () -> userService.updateUserStatus(adminId, deactivateRequest));
    }

    @Test
    void getUserByIdThrowsNotFoundWhenUnknown() {
        UUID unknownId = UUID.randomUUID();
        when(userRepository.findById(unknownId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.getUserById(unknownId));
    }

    @Test
    void getAdminUsersQueriesPagedUsersWithFilter() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, Role.ROLE_CUSTOMER, true);
        Pageable pageable = PageRequest.of(0, 20);
        when(userRepository.findAll(ArgumentMatchers.<Specification<User>>any(), ArgumentMatchers.eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(user), pageable, 1));

        AdminUserFilterRequest filter = new AdminUserFilterRequest();
        filter.setRole(Role.ROLE_CUSTOMER);
        Page<UserResponse> result = userService.getAdminUsers(filter, pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals(userId, result.getContent().getFirst().getId());
    }

    @Test
    void getCurrentUserProfileExposesAuthProviderAndParsedLinkedProviders() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, Role.ROLE_CUSTOMER, true);
        user.setAuthProvider(AuthProvider.GOOGLE);
        user.setLinkedProviders("EMAIL,GOOGLE");

        when(currentUserService.getUserId()).thenReturn(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(orderRepository.countByCustomerId(userId)).thenReturn(0L);
        when(wishlistRepository.countActiveByUserId(userId)).thenReturn(0L);
        when(userAddressRepository.countByUserId(userId)).thenReturn(0);

        UserResponse response = userService.getCurrentUserProfile();
        assertEquals(AuthProvider.GOOGLE, response.getAuthProvider());
        assertEquals(List.of("EMAIL", "GOOGLE"), response.getLinkedProviders());
    }

    private User createUser(UUID id, Role role, boolean active) {
        User user = new User();
        user.setId(id);
        user.setEmail("user@test.com");
        user.setRole(role);
        user.setActive(active);
        user.setTier("Member");
        return user;
    }
}
