package com.ma.backend.modules.order.service;

import com.ma.backend.modules.order.dto.request.CheckoutPreviewRequest;
import com.ma.backend.modules.order.dto.request.PlaceOrderRequest;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;

import java.util.UUID;

public interface CheckoutService {

    CheckoutPreviewResponse previewCheckout(CheckoutPreviewRequest request);

    CheckoutOrderResponse placeOrder(PlaceOrderRequest request, String headerIdempotencyKey);

    /** Changes an unpaid KHQR order to cash on delivery. Returns the PAID order if the QR was paid in the meantime. */
    CheckoutOrderResponse switchToCashOnDelivery(UUID orderId);
}
