package com.ma.backend.modules.order.controller;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.service.CheckoutService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CheckoutControllerTest {

    @Mock
    private CheckoutService checkoutService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new CheckoutController(checkoutService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void previewCheckoutReturnsCalculatedTotalsAndValidatesAddressId() throws Exception {
        UUID addressId = UUID.randomUUID();
        CheckoutPreviewResponse preview = CheckoutPreviewResponse.builder()
                .items(List.of())
                .totalQuantity(2)
                .subtotal(new BigDecimal("80.00"))
                .shippingFee(new BigDecimal("2.50"))
                .discountAmount(new BigDecimal("0.00"))
                .totalAmount(new BigDecimal("82.50"))
                .currency("USD")
                .exchangeRate(new BigDecimal("4100.00"))
                .paymentMethod("BAKONG_KHQR")
                .build();

        when(checkoutService.previewCheckout(any())).thenReturn(preview);

        mockMvc.perform(post("/api/v1/checkout/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\":\"" + addressId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.payload.totalAmount").value(82.50));

        mockMvc.perform(post("/api/v1/checkout/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void placeOrderPassesIdempotencyHeaderAndMapsErrors() throws Exception {
        UUID addressId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        CheckoutOrderResponse orderResponse = CheckoutOrderResponse.builder()
                .orderId(orderId)
                .orderNumber("MA-1234567890AB")
                .status(OrderStatus.PAYMENT_PENDING)
                .totalAmount(new BigDecimal("120.00"))
                .currency("USD")
                .build();

        when(checkoutService.placeOrder(any(), eq("hdr-idem-1"))).thenReturn(orderResponse);

        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Idempotency-Key", "hdr-idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\":\"" + addressId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statusCode").value(201))
                .andExpect(jsonPath("$.payload.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.payload.status").value("PAYMENT_PENDING"));

        when(checkoutService.placeOrder(any(), eq("hdr-conflict")))
                .thenThrow(new ConflictException("Insufficient stock"));
        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Idempotency-Key", "hdr-conflict")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\":\"" + addressId + "\"}"))
                .andExpect(status().isConflict());

        when(checkoutService.placeOrder(any(), eq("hdr-missing-addr")))
                .thenThrow(new ResourceNotFoundException("Shipping address not found."));
        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Idempotency-Key", "hdr-missing-addr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\":\"" + addressId + "\"}"))
                .andExpect(status().isNotFound());

        when(checkoutService.placeOrder(any(), eq("hdr-unauth")))
                .thenThrow(new UnauthorizedException("Authentication is required"));
        mockMvc.perform(post("/api/v1/checkout/place-order")
                        .header("Idempotency-Key", "hdr-unauth")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingAddressId\":\"" + addressId + "\"}"))
                .andExpect(status().isUnauthorized());
    }
}
