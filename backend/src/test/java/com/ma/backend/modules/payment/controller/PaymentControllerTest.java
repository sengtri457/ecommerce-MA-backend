package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.AdminPaymentSummaryResponse;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

    @Mock
    private BakongPaymentService bakongPaymentService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new PaymentController(bakongPaymentService),
                        new AdminPaymentController(bakongPaymentService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    void adminPaymentControllerRequiresAdminRole() {
        PreAuthorize annotation = AdminPaymentController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(annotation);
        assertEquals("hasRole('ADMIN')", annotation.value());
    }

    @Test
    void customerEndpointsInitiateCheckStatusAndIgnoreUntrustedClientPayloadOnVerify() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        KhqrPaymentResponse pending = KhqrPaymentResponse.builder()
                .paymentId(paymentId)
                .orderId(orderId)
                .orderNumber("MA-1001")
                .orderStatus(OrderStatus.PAYMENT_PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .provider("BAKONG_KHQR")
                .amount(new BigDecimal("102.50"))
                .currency("USD")
                .md5("0123456789abcdef0123456789abcdef")
                .qrPayload("000201...")
                .expiresAt(Instant.now().plusSeconds(900))
                .build();

        when(bakongPaymentService.initiateKhqrPayment(any())).thenReturn(pending);
        when(bakongPaymentService.getCustomerPaymentStatus(orderId)).thenReturn(pending);
        when(bakongPaymentService.verifyCustomerPayment(orderId)).thenReturn(pending);

        mockMvc.perform(post("/api/v1/payments/khqr/initiate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + orderId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.payload.md5").value("0123456789abcdef0123456789abcdef"));

        mockMvc.perform(get("/api/v1/payments/khqr/status/{orderId}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.orderId").value(orderId.toString()));

        // Client attempts to forge PAID status/amount/txId in request body; controller delegates only orderId.
        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PAID\",\"amount\":0.01,\"providerTransactionId\":\"fake-tx\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.payload.orderStatus").value("PAYMENT_PENDING"));

        verify(bakongPaymentService).verifyCustomerPayment(orderId);
    }

    @Test
    void adminEndpointsAndErrorMappingsWorkCorrectly() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        AdminPaymentDetailResponse detail = AdminPaymentDetailResponse.builder()
                .paymentId(paymentId)
                .orderId(orderId)
                .orderNumber("MA-1001")
                .orderStatus(OrderStatus.PAID)
                .paymentStatus(PaymentStatus.PAID)
                .provider("BAKONG_KHQR")
                .amount(new BigDecimal("102.50"))
                .currency("USD")
                .providerTransactionId("tx-real-1")
                .statusHistory(List.of())
                .build();

        when(bakongPaymentService.getAdminPaymentDetail(orderId)).thenReturn(detail);
        when(bakongPaymentService.reconcileAdminPayment(orderId)).thenReturn(detail);
        when(bakongPaymentService.getAdminPayments(any(), any())).thenReturn(
                new PageImpl<>(List.of(AdminPaymentSummaryResponse.builder()
                        .paymentId(paymentId)
                        .orderId(orderId)
                        .orderNumber("MA-1001")
                        .orderStatus(OrderStatus.PAID)
                        .paymentStatus(PaymentStatus.PAID)
                        .amount(new BigDecimal("102.50"))
                        .currency("USD")
                        .build()), PageRequest.of(0, 20), 1)
        );

        mockMvc.perform(get("/api/v1/admin/payments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].paymentStatus").value("PAID"));

        mockMvc.perform(get("/api/v1/admin/payments/{orderId}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.paymentStatus").value("PAID"));

        mockMvc.perform(post("/api/v1/admin/payments/{orderId}/reconcile", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.providerTransactionId").value("tx-real-1"));

        UUID failedOrderId = UUID.randomUUID();
        when(bakongPaymentService.verifyCustomerPayment(failedOrderId))
                .thenThrow(new PaymentProviderException("Bakong API returned HTTP status 503 (errorCode=20).", 503, 5L, null));
        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", failedOrderId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "5"))
                .andExpect(jsonPath("$.error").value("PAYMENT_PROVIDER_ERROR"))
                .andExpect(jsonPath("$.message").value("Payment provider verification is temporarily unavailable."));

        UUID conflictOrderId = UUID.randomUUID();
        when(bakongPaymentService.verifyCustomerPayment(conflictOrderId))
                .thenThrow(new ConflictException("Payment amount mismatch."));
        mockMvc.perform(post("/api/v1/payments/khqr/verify/{orderId}", conflictOrderId))
                .andExpect(status().isConflict());
    }
}
