package com.ma.backend.modules.inventory.dto;

import java.util.UUID;

public record ReservationItemCommand(
        UUID variantId,
        int quantity
) {}
