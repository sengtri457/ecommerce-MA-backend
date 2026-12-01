package com.ma.backend.modules.catalog.converter;

import com.ma.backend.modules.catalog.dto.request.ProductMultipartRequest;
import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StringToProductRequestConverterTest {

    private StringToProductRequestConverter converter;
    private DefaultFormattingConversionService conversionService;

    @BeforeEach
    void setUp() {
        converter = new StringToProductRequestConverter(JsonMapper.builder().build());
        conversionService = new DefaultFormattingConversionService();
        conversionService.addConverter(converter);
    }

    @Test
    void shouldBindJsonStringToProductMultipartRequest() {
        UUID subcategoryId = UUID.randomUUID();
        String json = """
                {
                  "subcategoryId": "%s",
                  "title": "Cashmere Coat",
                  "brand": "MA Atelier",
                  "originalPrice": 450.00,
                  "discountPercent": 15,
                  "isNew": true,
                  "isFeatured": false,
                  "variants": [
                    {
                      "sku": "MA-COAT-M",
                      "colorName": "Noir",
                      "colorHex": "#111111",
                      "size": "M",
                      "stockQuantity": 10
                    }
                  ]
                }
                """.formatted(subcategoryId);

        ProductMultipartRequest target = new ProductMultipartRequest();
        WebDataBinder binder = new WebDataBinder(target);
        binder.setConversionService(conversionService);
        binder.bind(new MutablePropertyValues().add("product", json));

        BindingResult result = binder.getBindingResult();
        assertFalse(result.hasErrors());
        ProductRequest bound = target.getProduct();
        assertNotNull(bound);
        assertEquals(subcategoryId, bound.subcategoryId());
        assertEquals("Cashmere Coat", bound.title());
        assertEquals(new BigDecimal("450.00"), bound.originalPrice());
        assertEquals(1, bound.variants().size());
        assertEquals("MA-COAT-M", bound.variants().getFirst().sku());
    }

    @Test
    void shouldReturnNullWhenSourceIsBlank() {
        assertNull(converter.convert("   "));
        assertNull(converter.convert(null));
    }

    @Test
    void shouldFailBindingWithClearMessageWhenJsonIsInvalid() {
        ProductMultipartRequest target = new ProductMultipartRequest();
        WebDataBinder binder = new WebDataBinder(target);
        binder.setConversionService(conversionService);
        binder.bind(new MutablePropertyValues().add("product", "{invalid-json"));

        BindingResult result = binder.getBindingResult();
        assertTrue(result.hasFieldErrors("product"));
    }
}
