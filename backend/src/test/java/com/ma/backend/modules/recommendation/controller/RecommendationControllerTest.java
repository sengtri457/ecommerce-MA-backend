package com.ma.backend.modules.recommendation.controller;

import com.ma.backend.common.exception.GlobalExceptionHandler;
import com.ma.backend.common.exception.RateLimitExceededException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.recommendation.dto.response.RecommendationFeedResponse;
import com.ma.backend.modules.recommendation.dto.response.RecommendedProductResponse;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;
import com.ma.backend.modules.recommendation.service.RecommendationEventService;
import com.ma.backend.modules.recommendation.service.RecommendationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RecommendationControllerTest {

    @Mock
    private RecommendationService recommendationService;
    @Mock
    private RecommendationEventService recommendationEventService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new RecommendationController(recommendationService, recommendationEventService)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void readEndpointsReturnStandardEnvelopeAndValidateParameters() throws Exception {
        UUID deptId = UUID.randomUUID();
        RecommendationFeedResponse forYouFeed = sampleFeed(RecommendationSurface.HOME_FOR_YOU, RecommendationStrategy.HYBRID);
        RecommendationFeedResponse similarFeed = sampleFeed(RecommendationSurface.PRODUCT_SIMILAR, RecommendationStrategy.SIMILAR);
        RecommendationFeedResponse bagFeed = sampleFeed(RecommendationSurface.BAG_CROSS_SELL, RecommendationStrategy.COMPLEMENTARY);

        when(recommendationService.getForYou(eq(8), eq(deptId), eq(List.of(10, 11)), eq(List.of(12))))
                .thenReturn(forYouFeed);
        when(recommendationService.getSimilarProducts(101, 6)).thenReturn(similarFeed);
        when(recommendationService.getCartCrossSell(6, List.of(10, 20))).thenReturn(bagFeed);

        mockMvc.perform(get("/api/v1/recommendations/for-you")
                        .param("departmentId", deptId.toString())
                        .param("recentProductIds", "10,11")
                        .param("excludeProductIds", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.message").value("Recommendations retrieved successfully"))
                .andExpect(jsonPath("$.payload.surface").value("HOME_FOR_YOU"))
                .andExpect(jsonPath("$.payload.strategy").value("HYBRID"))
                .andExpect(jsonPath("$.payload.items[0].product.id").value(104))
                .andExpect(jsonPath("$.payload.items[0].reason").value("Similar style"));

        mockMvc.perform(get("/api/v1/recommendations/products/101/similar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.surface").value("PRODUCT_SIMILAR"));

        mockMvc.perform(get("/api/v1/recommendations/cart-cross-sell")
                        .param("seedProductIds", "10,20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.surface").value("BAG_CROSS_SELL"));

        when(recommendationService.getSimilarProducts(999, 6))
                .thenThrow(new ResourceNotFoundException("Product not found."));
        mockMvc.perform(get("/api/v1/recommendations/products/999/similar"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void readEndpointsRejectInvalidLimitsProductIdsAndCsvParams() throws Exception {
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("limit", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("limit", "21"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/products/0/similar"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/products/-1/similar"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("recentProductIds", "abc,-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("recentProductIds", "1,2,"))
                .andExpect(status().isBadRequest());

        String elevenIds = csvRange(1, 11);
        String twentyOneIds = csvRange(1, 21);
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("recentProductIds", elevenIds))
                .andExpect(status().isBadRequest());
        String elevenDuplicates = "1,1,1,1,1,1,1,1,1,1,1";
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("recentProductIds", elevenDuplicates))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/for-you").param("excludeProductIds", twentyOneIds))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/recommendations/cart-cross-sell").param("seedProductIds", twentyOneIds))
                .andExpect(status().isBadRequest());
    }

    @Test
    void viewsAndEventsEndpointsReturnExpectedStatuses() throws Exception {
        mockMvc.perform(post("/api/v1/recommendations/views")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":101}"))
                .andExpect(status().isNoContent());
        verify(recommendationEventService).recordProductView(101);

        mockMvc.perform(post("/api/v1/recommendations/views")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));

        doThrow(new UnauthorizedException("Authentication is required"))
                .when(recommendationEventService).recordProductView(102);
        mockMvc.perform(post("/api/v1/recommendations/views")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":102}"))
                .andExpect(status().isUnauthorized());

        doThrow(new ResourceNotFoundException("Product not found."))
                .when(recommendationEventService).recordProductView(404);
        mockMvc.perform(post("/api/v1/recommendations/views")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":404}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "CLICK",
                                  "productId": 104,
                                  "strategy": "HYBRID",
                                  "position": 0,
                                  "sessionKey": "guest-uuid"
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "INVALID",
                                  "eventType": "CLICK",
                                  "productId": 104,
                                  "strategy": "HYBRID"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "CLICK",
                                  "productId": -5,
                                  "strategy": "HYBRID"
                                }
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "CLICK",
                                  "productId": 104,
                                  "strategy": "HYBRID",
                                  "position": -1
                                }
                                """))
                .andExpect(status().isBadRequest());

        String tooLongSession = "s".repeat(65);
        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "CLICK",
                                  "productId": 104,
                                  "strategy": "HYBRID",
                                  "sessionKey": "%s"
                                }
                                """.formatted(tooLongSession)))
                .andExpect(status().isBadRequest());

        doThrow(new RateLimitExceededException("Too many recommendation events."))
                .when(recommendationEventService).recordEvent(any(), any());
        mockMvc.perform(post("/api/v1/recommendations/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "surface": "HOME_FOR_YOU",
                                  "eventType": "IMPRESSION",
                                  "productId": 104,
                                  "strategy": "HYBRID"
                                }
                                """))
                .andExpect(status().isTooManyRequests());
    }

    private static String csvRange(int start, int endInclusive) {
        return IntStream.rangeClosed(start, endInclusive)
                .mapToObj(Integer::toString)
                .collect(Collectors.joining(","));
    }

    private static RecommendationFeedResponse sampleFeed(
            RecommendationSurface surface,
            RecommendationStrategy strategy
    ) {
        ProductResponse product = new ProductResponse(
                104,
                UUID.randomUUID(),
                "Merino Turtleneck",
                "MA ATELIER",
                "Soft knit",
                "Merino wool",
                "Hand wash",
                new BigDecimal("85.00"),
                new BigDecimal("110.00"),
                23,
                new BigDecimal("4.8"),
                14,
                true,
                false,
                Instant.now(),
                Instant.now(),
                List.of(),
                List.of(),
                null
        );
        return new RecommendationFeedResponse(
                surface,
                strategy,
                List.of(new RecommendedProductResponse(product, "Similar style", 84.5, strategy))
        );
    }
}
