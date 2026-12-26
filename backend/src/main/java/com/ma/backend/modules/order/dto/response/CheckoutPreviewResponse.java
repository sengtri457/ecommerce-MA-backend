package com.ma.backend.modules.order.dto.response;

import com.ma.backend.modules.cms.dto.response.PaymentMethodOptionResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckoutPreviewResponse {
    private List<CheckoutItemSnapshotResponse> items;
    private ShippingAddressSnapshotResponse shippingAddress;
    private int totalQuantity;
    private BigDecimal subtotal;
    private BigDecimal shippingFee;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private String appliedPromoCode;
    private String currency;
    private BigDecimal exchangeRate;
    private String paymentMethod;
    private List<PaymentMethodOptionResponse> availablePaymentMethods;
    private LocalDate estimatedShipDate;
    private Integer refundWindowDays;
}
