package com.ma.backend.modules.address.controller;

import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.address.dto.request.AddressRequest;
import com.ma.backend.modules.address.dto.response.AddressResponse;
import com.ma.backend.modules.address.service.UserAddressService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/address")
@RequiredArgsConstructor
public class UserAddressController {

    private final UserAddressService userAddressService;

    @PostMapping
    public ResponseEntity<SuccessResponse<AddressResponse>> createAddress(
            @Valid @RequestBody AddressRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponseUtil.success(
                        HttpStatus.CREATED,
                        "Address created successfully",
                        userAddressService.createAddress(request)
                )
        );
    }

    @PutMapping("/{addressId}")
    public ResponseEntity<SuccessResponse<AddressResponse>> updateAddress(
            @PathVariable UUID addressId,
            @Valid @RequestBody AddressRequest request
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Address updated successfully",
                        userAddressService.updateAddress(addressId, request)
                )
        );
    }

    @DeleteMapping("/{addressId}")
    public ResponseEntity<Void> deleteAddress(
            @PathVariable UUID addressId
    ) {
        userAddressService.deleteAddress(addressId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{addressId}/default")
    public ResponseEntity<Void> setDefaultAddress(
            @PathVariable UUID addressId
    ) {
        userAddressService.setDefaultAddress(addressId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{addressId}")
    public ResponseEntity<SuccessResponse<AddressResponse>> getAddressById(
            @PathVariable UUID addressId
    ) {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Address retrieved successfully",
                        userAddressService.getAddressById(addressId)
                )
        );
    }

    @GetMapping
    public ResponseEntity<SuccessResponse<List<AddressResponse>>> getAddresses() {
        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        "Addresses retrieved successfully",
                        userAddressService.getAddresses()
                )
        );
    }
}
