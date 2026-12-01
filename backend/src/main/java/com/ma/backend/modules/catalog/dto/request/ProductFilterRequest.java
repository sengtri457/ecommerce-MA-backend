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
public class ProductFilterRequest extends BaseProductFilterRequest {

    private Boolean isNew = true;
    private Boolean isFeatured;
    private Boolean active;
    private List<String> sizes = new ArrayList<>();
}

