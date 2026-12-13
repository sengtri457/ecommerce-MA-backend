package com.ma.backend.modules.order.service;

import com.ma.backend.modules.order.dto.request.CheckoutPreviewRequest;
import com.ma.backend.modules.order.dto.request.PlaceOrderRequest;
import com.ma.backend.modules.order.dto.response.CheckoutOrderResponse;
import com.ma.backend.modules.order.dto.response.CheckoutPreviewResponse;

public interface CheckoutService {

    CheckoutPreviewResponse previewCheckout(CheckoutPreviewRequest request);

    CheckoutOrderResponse placeOrder(PlaceOrderRequest request, String headerIdempotencyKey);
}
