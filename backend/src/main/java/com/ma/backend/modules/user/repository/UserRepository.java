package com.ma.backend.modules.user.repository;

import com.ma.backend.modules.address.entity.UserAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserRepository extends JpaRepository<UserAddress, UUID> {
}
