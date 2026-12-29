package com.ma.backend.modules.order.controller;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.service.CheckoutService;
import com.ma.backend.modules.order.service.OrderService;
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
class OrderControllerTest {

    @Mock
    private OrderService orderService;

    @Mock
    private CheckoutService checkoutService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new CustomerOrderController(orderService, checkoutService),
                        new AdminOrderController(orderService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    void adminOrderControllerRequiresAdminRole() {
        PreAuthorize annotation = AdminOrderController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(annotation);
        assertEquals("hasRole('ADMIN')", annotation.value());
    }

    @Test
    void customerEndpointsReturnPaginatedListDetailAndCancel() throws Exception {
        UUID orderId = UUID.randomUUID();
        OrderSummaryResponse summary = OrderSummaryResponse.builder()
                .orderId(orderId)
                .orderNumber("MA-1001")
                .status(OrderStatus.PAYMENT_PENDING)
                .itemCount(2)
                .totalAmount(new BigDecimal("100.00"))
                .currency("USD")
                .build();

        OrderDetailResponse detail = OrderDetailResponse.builder()
                .orderId(orderId)
                .orderNumber("MA-1001")
                .status(OrderStatus.CANCELLED)
                .totalAmount(new BigDecimal("100.00"))
                .build();

        when(orderService.getCustomerOrders(any(), any()))
                .thenReturn(new PageImpl<>(List.of(summary), PageRequest.of(0, 20), 1));
        when(orderService.getCustomerOrderDetail(orderId)).thenReturn(detail);
        when(orderService.cancelCustomerOrder(eq(orderId), any())).thenReturn(detail);

        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].orderNumber").value("MA-1001"));

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.orderId").value(orderId.toString()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Ordered wrong size\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("CANCELLED"));

        UUID missingId = UUID.randomUUID();
        when(orderService.getCustomerOrderDetail(missingId))
                .thenThrow(new ResourceNotFoundException("Order not found."));
        mockMvc.perform(get("/api/v1/orders/{orderId}", missingId))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminEndpointsExecuteValidatedTransitionsAndReturnConflictOnInvalidState() throws Exception {
        UUID orderId = UUID.randomUUID();

        when(orderService.getAdminOrders(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        when(orderService.getAdminOrderDetail(orderId)).thenReturn(detailWithStatus(orderId, OrderStatus.PAID));
        when(orderService.markProcessing(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.PROCESSING));
        when(orderService.markReadyForPickup(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.READY_FOR_PICKUP));
        when(orderService.markDispatched(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.DISPATCHED));
        when(orderService.markOutForDelivery(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.OUT_FOR_DELIVERY));
        when(orderService.markDelivered(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.DELIVERED));
        when(orderService.cancelAdminOrder(eq(orderId), any()))
                .thenThrow(new ConflictException("Invalid order status transition from DELIVERED to CANCELLED."));
        when(orderService.refundOrder(eq(orderId), any())).thenReturn(detailWithStatus(orderId, OrderStatus.REFUNDED));

        mockMvc.perform(get("/api/v1/admin/orders"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/orders/{orderId}", orderId))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/process", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("PROCESSING"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/ready-for-pickup", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("READY_FOR_PICKUP"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/dispatch", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("DISPATCHED"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/out-for-delivery", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("OUT_FOR_DELIVERY"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/deliver", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("DELIVERED"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/cancel", orderId))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/refund", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.status").value("REFUNDED"));
    }

    private OrderDetailResponse detailWithStatus(UUID orderId, OrderStatus status) {
        return OrderDetailResponse.builder()
                .orderId(orderId)
                .orderNumber("MA-1001")
                .status(status)
                .totalAmount(new BigDecimal("100.00"))
                .build();
    }
}
