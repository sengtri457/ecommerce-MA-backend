package com.ma.backend.modules.catalog.dto.request;

import jakarta.validation.constraints.NotNull;

public record StockAdjustmentRequest(

        @NotNull(message = "Quantity is required.")
        Integer quantity

) {}
