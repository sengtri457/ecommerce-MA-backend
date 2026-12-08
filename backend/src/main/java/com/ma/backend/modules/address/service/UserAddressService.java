package com.ma.backend.modules.address.service;

import com.ma.backend.modules.address.dto.request.AddressRequest;
import com.ma.backend.modules.address.dto.response.AddressResponse;

import java.util.List;
import java.util.UUID;

public interface UserAddressService {
    AddressResponse createAddress(AddressRequest request);
    AddressResponse updateAddress(UUID addressId, AddressRequest request);
    void deleteAddress(UUID addressId);
    void setDefaultAddress(UUID addressId);
    AddressResponse getAddressById(UUID addressId);
    List<AddressResponse> getAddresses();

}
