package com.ma.backend.modules.recommendation.controller;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.response.SuccessResponse;
import com.ma.backend.common.util.ApiResponseUtil;
import com.ma.backend.modules.recommendation.dto.request.RecommendationEventRequest;
import com.ma.backend.modules.recommendation.dto.request.RecordProductViewRequest;
import com.ma.backend.modules.recommendation.dto.response.RecommendationFeedResponse;
import com.ma.backend.modules.recommendation.service.RecommendationEventService;
import com.ma.backend.modules.recommendation.service.RecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recommendations")
@RequiredArgsConstructor
@Tag(name = "Recommendations", description = "Smart product recommendations and engagement telemetry")
public class RecommendationController {

    private static final int MIN_LIMIT = 1;
    private static final int MAX_LIMIT = 20;
    private static final int MAX_RECENT_PRODUCT_IDS = 10;
    private static final int MAX_LIST_PRODUCT_IDS = 20;
    private static final String SUCCESS_MESSAGE = "Recommendations retrieved successfully";

    private final RecommendationService recommendationService;
    private final RecommendationEventService recommendationEventService;

    @GetMapping("/for-you")
    @Operation(
            summary = "Get personalized For You recommendations",
            description = "Returns personalized in-stock products for authenticated users or guest recent views, falling back to trending items."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Recommendations retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid limit or CSV product ID parameter")
    })
    public ResponseEntity<SuccessResponse<RecommendationFeedResponse>> getForYou(
            @Parameter(description = "Maximum items to return (1-20)")
            @RequestParam(defaultValue = "8") int limit,
            @Parameter(description = "Optional department filter UUID")
            @RequestParam(required = false) UUID departmentId,
            @Parameter(description = "Optional CSV of up to 10 recent positive product IDs")
            @RequestParam(required = false) String recentProductIds,
            @Parameter(description = "Optional CSV of up to 20 positive product IDs to exclude")
            @RequestParam(required = false) String excludeProductIds
    ) {
        validateLimit(limit);
        List<Integer> recentIds = parsePositiveIdCsv(recentProductIds, MAX_RECENT_PRODUCT_IDS, "recentProductIds");
        List<Integer> excludeIds = parsePositiveIdCsv(excludeProductIds, MAX_LIST_PRODUCT_IDS, "excludeProductIds");

        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        SUCCESS_MESSAGE,
                        recommendationService.getForYou(limit, departmentId, recentIds, excludeIds)
                )
        );
    }

    @GetMapping("/products/{productId}/similar")
    @Operation(
            summary = "Get similar / style-with product recommendations",
            description = "Returns active in-stock products related to the given product with subcategory diversity capping."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Recommendations retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid productId or limit"),
            @ApiResponse(responseCode = "404", description = "Product not found, inactive, or deleted")
    })
    public ResponseEntity<SuccessResponse<RecommendationFeedResponse>> getSimilarProducts(
            @Parameter(description = "Positive source product ID")
            @PathVariable Integer productId,
            @Parameter(description = "Maximum items to return (1-20)")
            @RequestParam(defaultValue = "6") int limit
    ) {
        if (productId == null || productId <= 0) {
            throw new BadRequestException("productId must be a positive integer.");
        }
        validateLimit(limit);

        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        SUCCESS_MESSAGE,
                        recommendationService.getSimilarProducts(productId, limit)
                )
        );
    }

    @GetMapping("/cart-cross-sell")
    @Operation(
            summary = "Get shopping bag cross-sell recommendations",
            description = "Returns complementary and co-purchased in-stock products for the active bag or guest seed IDs."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Recommendations retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid limit or seedProductIds parameter")
    })
    public ResponseEntity<SuccessResponse<RecommendationFeedResponse>> getCartCrossSell(
            @Parameter(description = "Maximum items to return (1-20)")
            @RequestParam(defaultValue = "6") int limit,
            @Parameter(description = "Optional CSV of up to 20 positive seed product IDs")
            @RequestParam(required = false) String seedProductIds
    ) {
        validateLimit(limit);
        List<Integer> seedIds = parsePositiveIdCsv(seedProductIds, MAX_LIST_PRODUCT_IDS, "seedProductIds");

        return ResponseEntity.ok(
                ApiResponseUtil.success(
                        SUCCESS_MESSAGE,
                        recommendationService.getCartCrossSell(limit, seedIds)
                )
        );
    }

    @PostMapping("/views")
    @Operation(
            summary = "Record authenticated user product view",
            description = "Atomically upserts a user_product_views row and prunes oldest entries beyond the configured cap."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "View recorded"),
            @ApiResponse(responseCode = "400", description = "Invalid request body"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "404", description = "Product not found, inactive, or deleted")
    })
    public ResponseEntity<Void> recordProductView(@Valid @RequestBody RecordProductViewRequest request) {
        recommendationEventService.recordProductView(request.productId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/events")
    @Operation(
            summary = "Record recommendation engagement event",
            description = "Records IMPRESSION, CLICK, or ADD_TO_BAG telemetry for guest or authenticated shoppers."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Event accepted"),
            @ApiResponse(responseCode = "400", description = "Invalid request payload"),
            @ApiResponse(responseCode = "404", description = "Referenced product not found"),
            @ApiResponse(responseCode = "429", description = "Rate limit exceeded")
    })
    public ResponseEntity<Void> recordEvent(
            @Valid @RequestBody RecommendationEventRequest request,
            HttpServletRequest httpRequest
    ) {
        recommendationEventService.recordEvent(request, extractClientIp(httpRequest));
        return ResponseEntity.accepted().build();
    }

    private void validateLimit(int limit) {
        if (limit < MIN_LIMIT || limit > MAX_LIMIT) {
            throw new BadRequestException("limit must be between " + MIN_LIMIT + " and " + MAX_LIMIT + ".");
        }
    }

    private List<Integer> parsePositiveIdCsv(String rawCsv, int maxSize, String paramName) {
        if (rawCsv == null || rawCsv.isBlank()) {
            return List.of();
        }
        String[] tokens = rawCsv.split(",", -1);
        Set<Integer> parsed = new LinkedHashSet<>();
        for (String token : tokens) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException(paramName + " must contain only positive integers separated by commas.");
            }
            int value;
            try {
                value = Integer.parseInt(trimmed);
            } catch (NumberFormatException ex) {
                throw new BadRequestException(paramName + " must contain only positive integers separated by commas.");
            }
            if (value <= 0) {
                throw new BadRequestException(paramName + " must contain only positive integers.");
            }
            parsed.add(value);
        }
        if (parsed.size() > maxSize) {
            throw new BadRequestException(paramName + " must contain at most " + maxSize + " product IDs.");
        }
        return new ArrayList<>(parsed);
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwardedFor)) {
            int commaIdx = forwardedFor.indexOf(',');
            return (commaIdx > 0 ? forwardedFor.substring(0, commaIdx) : forwardedFor).trim();
        }
        return request.getRemoteAddr();
    }
}
