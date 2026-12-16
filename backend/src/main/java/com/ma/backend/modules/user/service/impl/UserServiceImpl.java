package com.ma.backend.modules.user.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.user.dto.request.AdminUserFilterRequest;
import com.ma.backend.modules.user.dto.request.AdminUserRoleUpdateRequest;
import com.ma.backend.modules.user.dto.request.AdminUserStatusUpdateRequest;
import com.ma.backend.modules.user.dto.request.UserProfileUpdateRequest;
import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.mapper.UserMapper;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.UserService;
import com.ma.backend.modules.wishlist.repository.WishlistRepository;
import com.ma.backend.security.service.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final WishlistRepository wishlistRepository;
    private final UserAddressRepository userAddressRepository;
    private final UserMapper userMapper;
    private final CurrentUserService currentUserService;

    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUserProfile() {
        User user = loadActiveCurrentUser();
        return enrichProfileCounts(userMapper.toResponse(user), user.getId());
    }

    @Override
    @Transactional
    public UserResponse updateCurrentUserProfile(UserProfileUpdateRequest request) {
        User user = loadActiveCurrentUser();
        user.setFullName(normalizeNullable(request.getFullName()));
        user.setPhoneNumber(normalizeNullable(request.getPhoneNumber()));
        user.setAvatarUrl(normalizeNullable(request.getAvatarUrl()));
        User saved = userRepository.save(user);
        return enrichProfileCounts(userMapper.toResponse(saved), saved.getId());
    }

    private UserResponse enrichProfileCounts(UserResponse response, UUID userId) {
        response.setOrdersCount(orderRepository.countByCustomerId(userId));
        response.setWishlistCount(wishlistRepository.countActiveByUserId(userId));
        response.setAddressesCount((long) userAddressRepository.countByUserId(userId));
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserResponse> getAdminUsers(AdminUserFilterRequest filter, Pageable pageable) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null) {
                if (StringUtils.hasText(filter.getSearchTerm())) {
                    String keyword = "%" + filter.getSearchTerm().trim().toLowerCase(Locale.ROOT) + "%";
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("email")), keyword),
                            cb.like(cb.lower(root.get("fullName")), keyword)
                    ));
                }
                if (filter.getRole() != null) {
                    predicates.add(cb.equal(root.get("role"), filter.getRole()));
                }
                if (filter.getActive() != null) {
                    predicates.add(cb.equal(root.get("isActive"), filter.getActive()));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return userRepository.findAll(spec, pageable).map(userMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateUserRole(UUID targetUserId, AdminUserRoleUpdateRequest request) {
        UUID actorId = currentUserService.getUserId();
        if (targetUserId.equals(actorId) && request.getRole() != Role.ROLE_ADMIN) {
            throw new BadRequestException("Administrators cannot demote their own account.");
        }

        User target = userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Role previousRole = target.getRole();
        target.setRole(request.getRole());
        User saved = userRepository.save(target);

        log.info(
                "AUDIT user_role_changed actorId={} targetUserId={} previousRole={} newRole={} reason={}",
                actorId,
                targetUserId,
                previousRole,
                saved.getRole(),
                sanitizeAuditReason(request.getReason())
        );

        return userMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse updateUserStatus(UUID targetUserId, AdminUserStatusUpdateRequest request) {
        UUID actorId = currentUserService.getUserId();
        boolean newActive = Boolean.TRUE.equals(request.getActive());
        if (targetUserId.equals(actorId) && !newActive) {
            throw new BadRequestException("Administrators cannot deactivate their own account.");
        }

        User target = userRepository.findByIdForUpdate(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        boolean previousActive = target.isActive();
        target.setActive(newActive);
        User saved = userRepository.save(target);

        log.info(
                "AUDIT user_status_changed actorId={} targetUserId={} previousActive={} newActive={} reason={}",
                actorId,
                targetUserId,
                previousActive,
                saved.isActive(),
                sanitizeAuditReason(request.getReason())
        );

        return userMapper.toResponse(saved);
    }

    private User loadActiveCurrentUser() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
        return user;
    }

    private String normalizeNullable(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String sanitizeAuditReason(String reason) {
        if (!StringUtils.hasText(reason)) {
            return "none";
        }
        return reason.replaceAll("[\\r\\n]+", " ").trim();
    }
}
