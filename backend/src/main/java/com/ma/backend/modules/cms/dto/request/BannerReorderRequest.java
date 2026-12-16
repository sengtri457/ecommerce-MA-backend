package com.ma.backend.modules.cms.dto.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BannerReorderRequest {

    @NotEmpty(message = "Ordered banner IDs list cannot be empty")
    private List<UUID> orderedIds;
}
