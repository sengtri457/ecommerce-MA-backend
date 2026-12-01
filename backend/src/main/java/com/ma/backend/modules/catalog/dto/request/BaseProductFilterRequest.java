package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.DecimalMin;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
public abstract class BaseProductFilterRequest {

    private String searchTerm = "";

    private UUID departmentId;
    private UUID categoryId;
    private UUID subcategoryId;

    @DecimalMin(value = "0.0", message = "Minimum price cannot be negative.")
    private BigDecimal minPrice = BigDecimal.ZERO;

    @DecimalMin(value = "0.0", message = "Maximum price cannot be negative.")
    private BigDecimal maxPrice;
}
