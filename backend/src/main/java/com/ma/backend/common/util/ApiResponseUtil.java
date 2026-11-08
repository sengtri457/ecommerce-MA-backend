package com.ma.backend.common.util;

import com.ma.backend.common.response.ErrorResponse;
import com.ma.backend.common.response.PaginationResponse;
import com.ma.backend.common.response.SuccessResponse;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@NoArgsConstructor
public class ApiResponseUtil {
    // Success responses
    public static <T> SuccessResponse<T> success(
            HttpStatus status, String message, T payload) {

        return SuccessResponse.<T>builder()
                .statusCode(status.value())
                .message(message)
                .timestamp(LocalDateTime.now())
                .payload(payload)
                .build();
    }

    public static <T> SuccessResponse<T> success(
            HttpStatus status, String message) {

        return success(status, message, null);
    }

    public static <T> SuccessResponse<T> success(T payload) {
        return success(HttpStatus.OK, "Request successful", payload);
    }

    public static <T> SuccessResponse<T> success(String message, T payload) {
        return success(HttpStatus.OK, message, payload);
    }

    // Pagination response
    public static <T> PaginationResponse<List<T>> pagination(
            HttpStatus status, String message, Page<T> page) {

        return PaginationResponse.<List<T>>builder()
                .statusCode(status.value())
                .message(message)
                .page(page.getNumber() + 1)
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .empty(page.isEmpty())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .timestamp(LocalDateTime.now())
                .payload(page.getContent())
                .build();
    }

    public static <T> PaginationResponse<List<T>> pagination(String message, Page<T> page) {
        return pagination(HttpStatus.OK, message, page);
    }

    public static <T> PaginationResponse<List<T>> pagination(Page<T> page) {
        return pagination("Fetched successfully", page);
    }

    // Error responses
    public static ErrorResponse error(
            HttpStatus status,
            String error,
            String message,
            String path) {

        return ErrorResponse.builder()
                .statusCode(status.value())
                .error(error)
                .message(message)
                .timestamp(LocalDateTime.now())
                .path(path)
                .build();
    }

    public static ErrorResponse error(
            HttpStatus status,
            String error,
            String message,
            Map<String, String> details,
            String path) {

        return ErrorResponse.builder()
                .statusCode(status.value())
                .error(error)
                .message(message)
                .details(details)
                .timestamp(LocalDateTime.now())
                .path(path)
                .build();
    }

    public static ErrorResponse error(ErrorResponse errorResponse) {
        return errorResponse;
    }
}
