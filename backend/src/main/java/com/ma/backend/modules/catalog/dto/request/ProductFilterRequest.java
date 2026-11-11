package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.DecimalMin;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;


@Getter
@Setter
public class ProductFilterRequest {

    private String searchTerm = "";

    private UUID departmentId;
    private UUID categoryId;
    private UUID subcategoryId;

    private Boolean isNew = true;
    private Boolean isFeatured;

    @DecimalMin(value = "0.0", message = "Minimum price cannot be negative.")
    private BigDecimal minPrice = BigDecimal.ZERO;

    @DecimalMin(value = "0.0", message = "Maximum price cannot be negative.")
    private BigDecimal maxPrice;

    private List<String> sizes = new ArrayList<>();
}

