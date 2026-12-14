package com.ma.backend.modules.payment.controller;

import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.payment.dto.response.RefundResponse;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.service.RefundService;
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
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RefundControllerTest {

    @Mock
    private RefundService refundService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new CustomerRefundController(refundService),
                        new AdminRefundController(refundService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    void adminRefundControllerRequiresAdminRole() {
        PreAuthorize annotation = AdminRefundController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(annotation);
        assertEquals("hasRole('ADMIN')", annotation.value());
    }

    @Test
    void customerAndAdminRefundEndpointsReturnExpectedPayloadsAndValidateInput() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID refundId = UUID.randomUUID();

        RefundResponse requested = sample(refundId, orderId, RefundStatus.REQUESTED, OrderStatus.PAID, PaymentStatus.PAID);
        RefundResponse completed = sample(refundId, orderId, RefundStatus.COMPLETED, OrderStatus.REFUNDED, PaymentStatus.REFUNDED);

        when(refundService.submitCustomerRefundRequest(eq(orderId), any(), eq("idem-1"))).thenReturn(requested);
        when(refundService.getCustomerOrderRefund(orderId)).thenReturn(requested);
        when(refundService.getCustomerRefunds(any(), any()))
                .thenReturn(new PageImpl<>(List.of(requested), PageRequest.of(0, 20), 1));
        when(refundService.getAdminRefunds(any(), any()))
                .thenReturn(new PageImpl<>(List.of(requested), PageRequest.of(0, 20), 1));
        when(refundService.getAdminRefundDetail(refundId)).thenReturn(requested);
        when(refundService.approveRefund(eq(refundId), any()))
                .thenReturn(sample(refundId, orderId, RefundStatus.APPROVED, OrderStatus.PAID, PaymentStatus.PAID));
        when(refundService.rejectRefund(eq(refundId), any()))
                .thenReturn(sample(refundId, orderId, RefundStatus.REJECTED, OrderStatus.PAID, PaymentStatus.PAID));
        when(refundService.completeRefund(eq(refundId), any())).thenReturn(completed);

        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Too small\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payload.status").value("REQUESTED"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/refund-request", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/orders/{orderId}/refund-request", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.refundId").value(refundId.toString()));

        mockMvc.perform(get("/api/v1/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/refunds/{refundId}", refundId))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/approve", refundId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("APPROVED"));

        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/reject", refundId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Missing proof\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("REJECTED"));

        mockMvc.perform(post("/api/v1/admin/refunds/{refundId}/complete", refundId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payoutReference\":\"BK-999\",\"restockInventory\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("COMPLETED"))
                .andExpect(jsonPath("$.payload.paymentStatus").value("REFUNDED"));
    }

    private RefundResponse sample(
            UUID refundId,
            UUID orderId,
            RefundStatus status,
            OrderStatus orderStatus,
            PaymentStatus paymentStatus
    ) {
        return RefundResponse.builder()
                .refundId(refundId)
                .orderId(orderId)
                .orderNumber("MA-REF-100")
                .status(status)
                .orderStatus(orderStatus)
                .paymentStatus(paymentStatus)
                .amount(new BigDecimal("100.00"))
                .currency("USD")
                .reason("Size mismatch")
                .build();
    }
}
