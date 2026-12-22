package com.ma.backend.modules.recommendation.service.impl;

import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.catalog.dto.response.ProductImageResponse;
import com.ma.backend.modules.catalog.dto.response.ProductResponse;
import com.ma.backend.modules.catalog.dto.response.ProductVariantResponse;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductImage;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.mapper.ProductImageMapper;
import com.ma.backend.modules.catalog.mapper.ProductVariantMapper;
import com.ma.backend.modules.catalog.mapper.SubcategoryMapper;
import com.ma.backend.modules.catalog.repository.ProductImageRepository;
import com.ma.backend.modules.catalog.repository.ProductRepository;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.recommendation.config.RecommendationCacheConfig;
import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import com.ma.backend.modules.recommendation.dto.response.RecommendationFeedResponse;
import com.ma.backend.modules.recommendation.dto.response.RecommendedProductResponse;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.enums.RecommendationSurface;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.CandidateProduct;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.CartSignalRow;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.ProductMeta;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.UserSignalRow;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.ScoredCandidate;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.ScoringResult;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.SignalOrigin;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.WeightedSignal;
import com.ma.backend.modules.recommendation.service.RecommendationService;
import com.ma.backend.security.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationServiceImpl implements RecommendationService {

    private final RecommendationQueryRepository recommendationQueryRepository;
    private final RecommendationScoringEngine scoringEngine;
    private final RecommendationProperties properties;
    private final ShippingPolicyProperties shippingPolicyProperties;
    private final CurrentUserService currentUserService;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductImageMapper productImageMapper;
    private final ProductVariantMapper productVariantMapper;
    private final SubcategoryMapper subcategoryMapper;

    @Override
    public RecommendationFeedResponse getForYou(
            int limit,
            UUID departmentId,
            List<Integer> recentProductIds,
            List<Integer> excludeProductIds
    ) {
        Instant now = Instant.now();
        Instant signalSince = now.minus(Duration.ofDays(properties.getSignalWindowDays()));
        Instant recentPurchaseSince = now.minus(Duration.ofDays(properties.getRecentPurchaseExclusionDays()));
        int sourceLimit = properties.getSignalSourceLimit();
        RecommendationProperties.ForYouWeights w = properties.getForYou();

        List<WeightedSignal> signals = new ArrayList<>();
        Set<Integer> excludeIds = new LinkedHashSet<>();
        if (excludeProductIds != null) {
            excludeIds.addAll(excludeProductIds);
        }

        Set<Integer> serverViewedProductIds = new HashSet<>();
        Optional<UUID> optionalUserId = currentUserService.getOptionalUserId();
        if (optionalUserId.isPresent()) {
            UUID userId = optionalUserId.get();

            List<UserSignalRow> orderSignals = recommendationQueryRepository
                    .findRecentOrderSignals(userId, signalSince, sourceLimit);
            for (UserSignalRow row : orderSignals) {
                signals.add(new WeightedSignal(row.meta(), w.getOrderSignal(), SignalOrigin.ORDER));
            }

            List<CartSignalRow> cartSignals = recommendationQueryRepository.findUserCartSignals(userId);
            Set<Integer> seenCartProducts = new HashSet<>();
            for (CartSignalRow row : cartSignals) {
                Integer cartProductId = row.meta().productId();
                excludeIds.add(cartProductId);
                if (seenCartProducts.size() < sourceLimit && seenCartProducts.add(cartProductId)) {
                    signals.add(new WeightedSignal(row.meta(), w.getCartSignal(), SignalOrigin.CART));
                }
            }

            List<UserSignalRow> wishlistSignals = recommendationQueryRepository
                    .findWishlistSignals(userId, signalSince, sourceLimit);
            for (UserSignalRow row : wishlistSignals) {
                signals.add(new WeightedSignal(row.meta(), w.getWishlistSignal(), SignalOrigin.WISHLIST));
            }

            List<UserSignalRow> viewSignals = recommendationQueryRepository
                    .findProductViewSignals(userId, signalSince, sourceLimit);
            for (UserSignalRow row : viewSignals) {
                double decayWeight = resolveViewDecayWeight(row.signalAt(), now, w);
                signals.add(new WeightedSignal(row.meta(), decayWeight, SignalOrigin.VIEW));
                serverViewedProductIds.add(row.meta().productId());
            }

            excludeIds.addAll(recommendationQueryRepository
                    .findRecentlyPurchasedProductIds(userId, recentPurchaseSince));
        }

        if (recentProductIds != null && !recentProductIds.isEmpty()) {
            List<Integer> missingRecentIds = recentProductIds.stream()
                    .filter(id -> !serverViewedProductIds.contains(id))
                    .toList();
            if (!missingRecentIds.isEmpty()) {
                List<ProductMeta> recentMeta = recommendationQueryRepository
                        .findActiveProductMetaByIds(missingRecentIds);
                for (ProductMeta meta : recentMeta) {
                    signals.add(new WeightedSignal(meta, w.getGuestRecentView(), SignalOrigin.RECENT_VIEW));
                }
            }
        }

        ScoringResult result;
        if (signals.isEmpty()) {
            int trendingFetchLimit = excludeIds.isEmpty()
                    ? limit
                    : Math.min(limit + excludeIds.size(), 50);
            List<CandidateProduct> trendingCandidates = recommendationQueryRepository
                    .findTrendingCandidates(departmentId, trendingFetchLimit);
            result = scoringEngine.scoreForYou(
                    signals,
                    List.of(),
                    trendingCandidates,
                    excludeIds,
                    limit
            );
        } else {
            List<CandidateProduct> eligibleCandidates = recommendationQueryRepository
                    .findEligibleForYouCandidates(
                            departmentId,
                            excludeIds,
                            properties.getCandidatePoolLimit()
                    );
            result = scoringEngine.scoreForYou(
                    signals,
                    eligibleCandidates,
                    eligibleCandidates,
                    excludeIds,
                    limit
            );
        }
        return hydrateFeed(RecommendationSurface.HOME_FOR_YOU, result);
    }

    @Override
    @Cacheable(
            cacheNames = RecommendationCacheConfig.SIMILAR_PRODUCTS_CACHE,
            key = "#productId + ':' + #limit"
    )
    public RecommendationFeedResponse getSimilarProducts(Integer productId, int limit) {
        ProductMeta source = recommendationQueryRepository.findActiveProductMeta(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found."));

        List<CandidateProduct> candidates = recommendationQueryRepository
                .findSimilarCandidates(source, properties.getCandidatePoolLimit());
        ScoringResult result = scoringEngine.scoreSimilar(source, candidates, limit);
        return hydrateFeed(RecommendationSurface.PRODUCT_SIMILAR, result);
    }

    @Override
    public RecommendationFeedResponse getCartCrossSell(int limit, List<Integer> seedProductIds) {
        Set<Integer> effectiveSeedIds = new LinkedHashSet<>();
        BigDecimal authenticatedCartSubtotal = null;

        Optional<UUID> optionalUserId = currentUserService.getOptionalUserId();
        if (optionalUserId.isPresent()) {
            List<CartSignalRow> cartRows = recommendationQueryRepository.findUserCartSignals(optionalUserId.get());
            BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            for (CartSignalRow row : cartRows) {
                effectiveSeedIds.add(row.meta().productId());
                if (row.selected()) {
                    subtotal = subtotal.add(row.unitPrice().multiply(BigDecimal.valueOf(row.quantity())));
                }
            }
            authenticatedCartSubtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        }

        if (seedProductIds != null) {
            effectiveSeedIds.addAll(seedProductIds);
        }

        if (effectiveSeedIds.isEmpty()) {
            return new RecommendationFeedResponse(
                    RecommendationSurface.BAG_CROSS_SELL,
                    RecommendationStrategy.COMPLEMENTARY,
                    List.of()
            );
        }

        List<ProductMeta> seedProducts = recommendationQueryRepository.findActiveProductMetaByIds(effectiveSeedIds);
        if (seedProducts.isEmpty()) {
            return new RecommendationFeedResponse(
                    RecommendationSurface.BAG_CROSS_SELL,
                    RecommendationStrategy.COMPLEMENTARY,
                    List.of()
            );
        }

        List<CandidateProduct> candidates = recommendationQueryRepository
                .findBagCrossSellCandidates(effectiveSeedIds, properties.getCandidatePoolLimit());
        ScoringResult result = scoringEngine.scoreBagCrossSell(
                seedProducts,
                authenticatedCartSubtotal,
                shippingPolicyProperties.resolvedFreeThreshold(),
                candidates,
                limit
        );
        return hydrateFeed(RecommendationSurface.BAG_CROSS_SELL, result);
    }

    private RecommendationFeedResponse hydrateFeed(RecommendationSurface surface, ScoringResult result) {
        List<ScoredCandidate> scoredItems = result.items();
        if (scoredItems.isEmpty()) {
            return new RecommendationFeedResponse(surface, result.feedStrategy(), List.of());
        }

        List<Integer> productIds = scoredItems.stream()
                .map(ScoredCandidate::productId)
                .toList();
        Map<Integer, ProductResponse> hydratedProducts = hydrateProductsByIds(productIds);

        List<RecommendedProductResponse> items = new ArrayList<>(scoredItems.size());
        for (ScoredCandidate scored : scoredItems) {
            ProductResponse product = hydratedProducts.get(scored.productId());
            if (product != null) {
                items.add(new RecommendedProductResponse(
                        product,
                        scored.reason(),
                        scored.score(),
                        scored.strategy()
                ));
            }
        }
        return new RecommendationFeedResponse(surface, result.feedStrategy(), items);
    }

    private Map<Integer, ProductResponse> hydrateProductsByIds(Collection<Integer> productIds) {
        List<Product> products = productRepository.findActiveWithSubcategoryByIdIn(productIds);
        if (products.isEmpty()) {
            return Map.of();
        }

        Map<Integer, List<ProductImageResponse>> imagesByProductId = new HashMap<>();
        for (ProductImage image : productImageRepository
                .findByProductIdInOrderByProductIdAscDisplayOrderAsc(productIds)) {
            imagesByProductId
                    .computeIfAbsent(image.getProduct().getId(), k -> new ArrayList<>())
                    .add(productImageMapper.toResponse(image));
        }

        Map<Integer, List<ProductVariantResponse>> variantsByProductId = new HashMap<>();
        for (ProductVariant variant : productVariantRepository
                .findByProductIdInAndIsActiveTrueAndDeletedAtIsNullOrderByProductIdAscCreatedAtAsc(productIds)) {
            variantsByProductId
                    .computeIfAbsent(variant.getProduct().getId(), k -> new ArrayList<>())
                    .add(productVariantMapper.toResponse(variant));
        }

        Map<Integer, ProductResponse> responseMap = new HashMap<>(products.size());
        for (Product product : products) {
            Integer id = product.getId();
            responseMap.put(id, new ProductResponse(
                    id,
                    product.getUuidId(),
                    product.getTitle(),
                    product.getBrand(),
                    product.getDescription(),
                    product.getMaterial(),
                    product.getCare(),
                    product.getBasePrice(),
                    product.getOriginalPrice(),
                    product.getDiscountPercent(),
                    product.getRating(),
                    product.getReviewCount(),
                    product.getIsNew(),
                    product.getIsFeatured(),
                    product.getCreatedAt(),
                    product.getUpdatedAt(),
                    imagesByProductId.getOrDefault(id, List.of()),
                    variantsByProductId.getOrDefault(id, List.of()),
                    subcategoryMapper.toResponse(product.getSubcategory())
            ));
        }
        return responseMap;
    }

    private double resolveViewDecayWeight(
            Instant viewedAt,
            Instant now,
            RecommendationProperties.ForYouWeights weights
    ) {
        long ageDays = Math.max(0L, Duration.between(viewedAt, now).toDays());
        if (ageDays <= 7) {
            return weights.getViewRecent();
        }
        if (ageDays <= 30) {
            return weights.getViewMid();
        }
        return weights.getViewOld();
    }
}
