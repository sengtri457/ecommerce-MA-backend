package com.ma.backend.modules.address.repository;

import com.ma.backend.modules.address.entity.UserAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAddressRepository extends JpaRepository<UserAddress, UUID> {

    Optional<UserAddress> findByIdAndUserId(UUID id, UUID userId);

    List<UserAddress> findByUserId(UUID userId);

    int countByUserId(UUID userId);

    void deleteByUserId(UUID userId);

    @Modifying
    @Query(value = """
    UPDATE user_addresses
    SET is_default = false
    WHERE user_id = :userId
        AND is_default = true
    """, nativeQuery = true)
    void clearDefaultAddresses(@Param("userId") UUID userId);
}
