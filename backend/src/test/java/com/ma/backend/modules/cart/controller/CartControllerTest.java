package com.ma.backend.modules.cart.controller;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.cart.dto.response.CartItemResponse;
import com.ma.backend.modules.cart.dto.response.CartResponse;
import com.ma.backend.modules.cart.service.CartService;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CartControllerTest {

    @Mock
    private CartService cartService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new CartController(cartService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void getCurrentCartReturnsOkAnd401WhenUnauthenticated() throws Exception {
        UUID itemId = UUID.randomUUID();
        CartResponse cart = sampleCart(itemId);

        when(cartService.getCurrentCart()).thenReturn(cart);

        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.payload.totalLineItems").value(1))
                .andExpect(jsonPath("$.payload.estimatedSubtotal").value(100.00))
                .andExpect(jsonPath("$.payload.estimatedShippingFee").value(0.00))
                .andExpect(jsonPath("$.payload.freeShippingThreshold").value(100.00))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(100.00));

        when(cartService.getCurrentCart()).thenThrow(new UnauthorizedException("Authentication is required"));

        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void addItemValidatesRequestHandlesStockConflictAndReturnsCreated() throws Exception {
        UUID variantId = UUID.randomUUID();
        CartResponse cart = sampleCart(UUID.randomUUID());

        when(cartService.addItem(any())).thenReturn(cart);

        mockMvc.perform(post("/api/v1/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"" + variantId + "\",\"quantity\":2}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statusCode").value(201))
                .andExpect(jsonPath("$.payload.totalQuantity").value(2));

        mockMvc.perform(post("/api/v1/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"" + variantId + "\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));

        when(cartService.addItem(any())).thenThrow(new ConflictException("Requested quantity exceeds available stock."));

        mockMvc.perform(post("/api/v1/cart/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"" + variantId + "\",\"quantity\":5}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void updateRemoveAndClearCartWorkAndEnforceNotFound() throws Exception {
        UUID itemId = UUID.randomUUID();
        CartResponse cart = sampleCart(itemId);

        when(cartService.updateItem(eq(itemId), any())).thenReturn(cart);
        when(cartService.removeItem(itemId)).thenReturn(CartResponse.builder()
                .items(List.of())
                .totalLineItems(0)
                .totalQuantity(0)
                .selectedQuantity(0)
                .estimatedSubtotal(BigDecimal.ZERO)
                .currency("USD")
                .build());

        mockMvc.perform(put("/api/v1/cart/items/{cartItemId}", itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2,\"selected\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.items[0].id").value(itemId.toString()));

        UUID missingId = UUID.randomUUID();
        when(cartService.updateItem(eq(missingId), any()))
                .thenThrow(new ResourceNotFoundException("Cart item not found."));

        mockMvc.perform(put("/api/v1/cart/items/{cartItemId}", missingId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/cart/items/{cartItemId}", itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalLineItems").value(0));

        mockMvc.perform(delete("/api/v1/cart"))
                .andExpect(status().isNoContent());
        verify(cartService).clearCart();

        when(cartService.selectAllItems(false)).thenReturn(CartResponse.builder()
                .items(List.of())
                .totalLineItems(1)
                .totalQuantity(2)
                .selectedQuantity(0)
                .estimatedSubtotal(new BigDecimal("0.00"))
                .currency("USD")
                .build());

        mockMvc.perform(patch("/api/v1/cart/select-all").param("selected", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.selectedQuantity").value(0));
        verify(cartService).selectAllItems(false);

        when(cartService.moveItemToWishlist(itemId)).thenReturn(CartResponse.builder()
                .items(List.of())
                .totalLineItems(0)
                .totalQuantity(0)
                .selectedQuantity(0)
                .estimatedSubtotal(new BigDecimal("0.00"))
                .estimatedShippingFee(new BigDecimal("0.00"))
                .freeShippingThreshold(new BigDecimal("100.00"))
                .estimatedTotal(new BigDecimal("0.00"))
                .currency("USD")
                .build());

        mockMvc.perform(post("/api/v1/cart/items/{cartItemId}/move-to-wishlist", itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.totalLineItems").value(0))
                .andExpect(jsonPath("$.payload.estimatedTotal").value(0.00));
        verify(cartService).moveItemToWishlist(itemId);

        when(cartService.moveItemToWishlist(missingId))
                .thenThrow(new ResourceNotFoundException("Cart item not found."));

        mockMvc.perform(post("/api/v1/cart/items/{cartItemId}/move-to-wishlist", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));
    }

    private CartResponse sampleCart(UUID itemId) {
        CartItemResponse item = CartItemResponse.builder()
                .id(itemId)
                .variantId(UUID.randomUUID())
                .productId(10)
                .sku("MA-TEST-1")
                .title("Test Item")
                .brand("MA")
                .colorName("Noir")
                .colorHex("#111111")
                .size("M")
                .displayUnitPrice(new BigDecimal("50.00"))
                .originalPrice(new BigDecimal("70.00"))
                .lineTotal(new BigDecimal("100.00"))
                .quantity(2)
                .availableStock(10)
                .available(true)
                .selected(true)
                .build();

        return CartResponse.builder()
                .items(List.of(item))
                .totalLineItems(1)
                .totalQuantity(2)
                .selectedQuantity(2)
                .estimatedSubtotal(new BigDecimal("100.00"))
                .estimatedShippingFee(new BigDecimal("0.00"))
                .freeShippingThreshold(new BigDecimal("100.00"))
                .estimatedTotal(new BigDecimal("100.00"))
                .currency("USD")
                .pricingNote("Display prices only.")
                .build();
    }
}
