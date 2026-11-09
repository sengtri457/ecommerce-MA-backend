package com.ma.backend.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SuccessResponse<T> {
    private int statusCode;
    private String message;
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private T payload;
}
