package com.ma.backend.modules.address.service.impl;

import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.address.dto.response.AddressResponse;
import com.ma.backend.modules.address.entity.UserAddress;
import com.ma.backend.modules.address.mapper.AddressMapper;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.impl.UserProvisioningServiceImpl;
import com.ma.backend.security.jwt.SupabaseJwtAuthenticationConverter;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAddressOwnershipTest {

    @Mock
    private UserAddressRepository userAddressRepository;

    @Mock
    private UserRepository userRepository;

    private SupabaseJwtAuthenticationConverter jwtConverter;
    private UserAddressServiceImpl addressService;

    @BeforeEach
    void setUp() {
        jwtConverter = new SupabaseJwtAuthenticationConverter(new UserProvisioningServiceImpl(userRepository));
        addressService = new UserAddressServiceImpl(
                userAddressRepository,
                Mappers.getMapper(AddressMapper.class),
                userRepository,
                new CurrentUserService()
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void addressLookupUsesResolvedApplicationUserUuidAndDeniesCrossUserAccess() {
        UUID ownerId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID otherUserAddressId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        UUID ownAddressId = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");

        User owner = new User();
        owner.setId(ownerId);
        owner.setEmail("owner@test.com");
        owner.setRole(Role.ROLE_CUSTOMER);
        owner.setActive(true);

        Jwt jwt = new Jwt(
                "token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "ES256"),
                Map.of("sub", ownerId.toString(), "email", "owner@test.com")
        );

        when(userRepository.findById(ownerId)).thenReturn(Optional.of(owner));
        Authentication auth = jwtConverter.convert(jwt);
        SecurityContextHolder.getContext().setAuthentication(auth);

        UserAddress ownAddress = new UserAddress();
        ownAddress.setId(ownAddressId);
        ownAddress.setUser(owner);
        ownAddress.setLabel("Home");
        ownAddress.setStreet("Street 271");
        ownAddress.setCity("Phnom Penh");
        ownAddress.setCountry("Cambodia");

        when(userAddressRepository.findByIdAndUserId(ownAddressId, ownerId)).thenReturn(Optional.of(ownAddress));
        when(userAddressRepository.findByIdAndUserId(otherUserAddressId, ownerId)).thenReturn(Optional.empty());

        AddressResponse resolved = addressService.getAddressById(ownAddressId);
        assertEquals(ownAddressId, resolved.getId());
        verify(userAddressRepository).findByIdAndUserId(ownAddressId, ownerId);

        assertThrows(ResourceNotFoundException.class, () -> addressService.getAddressById(otherUserAddressId));
        verify(userAddressRepository).findByIdAndUserId(otherUserAddressId, ownerId);
    }

    @Test
    void nonUuidPrincipalIsRejectedWithUnauthorizedException() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("customer", "n/a", List.of())
        );

        assertThrows(UnauthorizedException.class, () -> addressService.getAddresses());
    }
}
