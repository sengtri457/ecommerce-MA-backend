package com.ma.backend.modules.address.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.address.dto.request.AddressRequest;
import com.ma.backend.modules.address.dto.response.AddressResponse;
import com.ma.backend.modules.address.entity.UserAddress;
import com.ma.backend.modules.address.mapper.AddressMapper;
import com.ma.backend.modules.address.repository.UserAddressRepository;
import com.ma.backend.modules.address.service.UserAddressService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserAddressServiceImpl implements UserAddressService {

    private final UserAddressRepository userAddressRepository;
    private final AddressMapper addressMapper;

    private final UserRepository userRepository;

    private final CurrentUserService currentUserService;

    @Override
    @Transactional
    public AddressResponse createAddress(AddressRequest request) {

        // find user and lock to prevent concurrent modification of shared data
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(
                () -> new ResourceNotFoundException("User not found.")
        );

        UserAddress address = addressMapper.toEntity(request);
        address.setUser(user);

        // in case first address auto set as default address
        boolean isFirstAddress = userAddressRepository.countByUserId(userId) == 0;
        boolean isDefaultAddress = Boolean.TRUE.equals(request.getIsDefault());
        if (isFirstAddress || isDefaultAddress) {
            userAddressRepository.clearDefaultAddresses(userId);
            address.setDefault(true);
        } else {
            address.setDefault(false);
        }

        address = userAddressRepository.save(address);

        return addressMapper.toResponse(address);
    }

    @Override
    @Transactional
    public AddressResponse updateAddress(UUID addressId, AddressRequest request) {

        UUID userId = currentUserService.getUserId();

        boolean makeDefault = Boolean.TRUE.equals(request.getIsDefault());

        // Lock user only when changing default
        if (makeDefault) {
            userRepository.findByIdForUpdate(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        }

        UserAddress existingAddress = userAddressRepository
                .findByIdAndUserId(addressId, userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Address not found."));

        addressMapper.toUpdateEntity(request, existingAddress);

        if (makeDefault) {
            userAddressRepository.clearDefaultAddresses(userId);
            existingAddress.setDefault(true);
        }

        return addressMapper.toResponse(
                userAddressRepository.save(existingAddress)
        );
    }

    @Override
    @Transactional
    public void deleteAddress(UUID addressId) {
        // find address with check user ownership
        UserAddress existingAddress = userAddressRepository.findByIdAndUserId(
                addressId,
                currentUserService.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("Cannot update, address not found.")
        );

        if (existingAddress.isDefault()) {
            throw new ConflictException(
                    "Please set another address as default before deleting this address."
            );
        }

        userAddressRepository.delete(existingAddress);
    }

    @Override
    @Transactional
    public void setDefaultAddress(UUID addressId) {

        UUID userId = currentUserService.getUserId();

        // Lock user first
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("User not found."));

        UserAddress address = userAddressRepository
                .findByIdAndUserId(addressId, userId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Address not found."));

        if (address.isDefault()) {
            return;
        }

        userAddressRepository.clearDefaultAddresses(userId);

        address.setDefault(true);
    }

    @Override
    @Transactional(readOnly = true)
    public AddressResponse getAddressById(UUID addressId) {
        UUID userId = currentUserService.getUserId();
        UserAddress address = userAddressRepository.findByIdAndUserId(
                addressId,
                userId).orElseThrow(
                () -> new ResourceNotFoundException("Cannot update, address not found.")
        );

        return addressMapper.toResponse(address);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AddressResponse> getAddresses() {
        UUID userId = currentUserService.getUserId();
        return userAddressRepository
                .findByUserId(userId)
                .stream()
                .map(addressMapper::toResponse)
                .toList();
    }
}
