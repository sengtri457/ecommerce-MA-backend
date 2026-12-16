package com.ma.backend.modules.cms.repository;

import com.ma.backend.modules.cms.entity.StoreSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StoreSettingsRepository extends JpaRepository<StoreSettings, UUID> {

    Optional<StoreSettings> findFirstByOrderByUpdatedAtAsc();
}
