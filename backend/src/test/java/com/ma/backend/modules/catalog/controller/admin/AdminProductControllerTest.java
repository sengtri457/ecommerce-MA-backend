package com.ma.backend.modules.catalog.controller.admin;

import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.catalog.dto.request.AdminDeletedProductFilterRequest;
import com.ma.backend.modules.catalog.dto.response.AdminDeletedProductResponse;
import com.ma.backend.modules.catalog.dto.response.DeletedCountResponse;
import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import com.ma.backend.modules.catalog.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AdminProductControllerTest {

    @Mock
    private ProductService productService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        AdminProductController controller = new AdminProductController(productService);
        PageableHandlerMethodArgumentResolver pageableResolver = new PageableHandlerMethodArgumentResolver();
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(pageableResolver)
                .build();
    }

    @Test
    void getDeletedProductsShouldBindInstantFiltersAndReturnPaginationResponse() throws Exception {
        UUID uuid = UUID.randomUUID();
        Instant deletedAt = Instant.parse("2026-11-20T10:15:30Z");
        AdminDeletedProductResponse item = new AdminDeletedProductResponse(
                42,
                uuid,
                "Silk Shirt",
                "MA",
                new BigDecimal("120.00"),
                new BigDecimal("150.00"),
                20,
                "https://example.supabase.co/storage/v1/object/public/catalog-media/products/42/img.png",
                "Women",
                "Clothing",
                "Shirts",
                true,
                deletedAt
        );

        when(productService.getDeletedProducts(any(AdminDeletedProductFilterRequest.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "deletedAt")), 1));

        mockMvc.perform(get("/api/v1/admin/products/deleted")
                        .param("searchTerm", "Silk")
                        .param("deletedFrom", "2026-11-01T00:00:00Z")
                        .param("deletedTo", "2026-12-01T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Deleted products retrieved successfully"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].id").value(42))
                .andExpect(jsonPath("$.payload[0].title").value("Silk Shirt"));

        ArgumentCaptor<AdminDeletedProductFilterRequest> filterCaptor = ArgumentCaptor.forClass(AdminDeletedProductFilterRequest.class);
        verify(productService).getDeletedProducts(filterCaptor.capture(), any(Pageable.class));
        assertEquals("Silk", filterCaptor.getValue().getSearchTerm());
        assertEquals(Instant.parse("2026-11-01T00:00:00Z"), filterCaptor.getValue().getDeletedFrom());
        assertEquals(Instant.parse("2026-12-01T23:59:59Z"), filterCaptor.getValue().getDeletedTo());
    }

    @Test
    void restoreProductShouldReturnNoContent() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/products/{id}/restore", 15))
                .andExpect(status().isNoContent());

        verify(productService).restoreProduct(15);
    }

    @Test
    void hardDeleteProductShouldReturnNoContent() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/products/{id}/permanent", 15))
                .andExpect(status().isNoContent());

        verify(productService).hardDeleteProduct(15);
    }

    @Test
    void hardDeleteProductShouldReturnConflictWhenDataIntegrityViolationOccurs() throws Exception {
        doThrow(new DataIntegrityViolationException("FK constraint"))
                .when(productService).hardDeleteProduct(15);

        mockMvc.perform(delete("/api/v1/admin/products/{id}/permanent", 15))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void clearDeletedProductsShouldReturnDeletedCount() throws Exception {
        when(productService.clearDeletedProducts()).thenReturn(new DeletedCountResponse(3));

        mockMvc.perform(delete("/api/v1/admin/products/deleted"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Deleted products cleared successfully"))
                .andExpect(jsonPath("$.payload.deletedCount").value(3));
    }

    @Test
    void getDeletedVariantsShouldReturnPaginationResponse() throws Exception {
        UUID variantId = UUID.randomUUID();
        ProductVariantResponse variant = new ProductVariantResponse(
                variantId,
                "MA-SKU-1",
                "Ivory",
                "#FFFFF0",
                "S",
                12,
                null,
                Instant.now()
        );

        when(productService.getDeletedVariants(eq("MA-SKU"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(variant), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/v1/admin/products/variants/deleted")
                        .param("searchTerm", "MA-SKU"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Deleted product variants retrieved successfully"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.payload[0].sku").value("MA-SKU-1"));
    }

    @Test
    void restoreVariantShouldReturnNoContent() throws Exception {
        UUID variantId = UUID.randomUUID();

        mockMvc.perform(patch("/api/v1/admin/products/variants/{id}/restore", variantId))
                .andExpect(status().isNoContent());

        verify(productService).restoreVariant(variantId);
    }

    @Test
    void restoreVariantShouldReturnNotFoundWhenMissing() throws Exception {
        UUID variantId = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Product variant not found."))
                .when(productService).restoreVariant(variantId);

        mockMvc.perform(patch("/api/v1/admin/products/variants/{id}/restore", variantId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value(404));
    }

    @Test
    void hardDeleteVariantShouldReturnNoContent() throws Exception {
        UUID variantId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/admin/products/variants/{id}/permanent", variantId))
                .andExpect(status().isNoContent());

        verify(productService).hardDeleteVariant(variantId);
    }

    @Test
    void clearDeletedVariantsShouldReturnDeletedCount() throws Exception {
        when(productService.clearDeletedVariants()).thenReturn(new DeletedCountResponse(7));

        mockMvc.perform(delete("/api/v1/admin/products/variants/deleted"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Deleted product variants cleared successfully"))
                .andExpect(jsonPath("$.payload.deletedCount").value(7));
    }
}
