package com.ma.backend.modules.order.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class OrderActionNoteRequest {

    @Size(max = 500, message = "Note must not exceed 500 characters")
    private String note;
}
