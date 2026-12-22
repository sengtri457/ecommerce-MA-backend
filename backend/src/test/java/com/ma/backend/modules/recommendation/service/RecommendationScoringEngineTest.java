package com.ma.backend.modules.recommendation.service;

import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.CandidateProduct;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.ProductMeta;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.ScoredCandidate;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.ScoringResult;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.SignalOrigin;
import com.ma.backend.modules.recommendation.service.RecommendationScoringEngine.WeightedSignal;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecommendationScoringEngineTest {

    private static final UUID DEPT_WOMEN = UUID.randomUUID();
    private static final UUID DEPT_MEN = UUID.randomUUID();
    private static final UUID CAT_OUTERWEAR = UUID.randomUUID();
    private static final UUID CAT_SHOES = UUID.randomUUID();
    private static final UUID CAT_BAGS = UUID.randomUUID();
    private static final UUID SUB_COATS = UUID.randomUUID();
    private static final UUID SUB_TRENCH = UUID.randomUUID();
    private static final UUID SUB_BOOTS = UUID.randomUUID();
    private static final UUID SUB_TOTES = UUID.randomUUID();

    private final RecommendationScoringEngine engine = new RecommendationScoringEngine(new RecommendationProperties());

    @Test
    void scoreSimilarRanksTaxonomyBrandPriceCoPurchaseAndEnforcesDiversityCap() {
        ProductMeta source = meta(1, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "100.00", "4.5", false);

        CandidateProduct sameSub1 = candidate(2, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "105.00", "4.8", true, 0, 0);
        CandidateProduct sameSub2 = candidate(3, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "110.00", "4.7", false, 0, 0);
        CandidateProduct sameSub3 = candidate(4, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "112.00", "4.6", false, 0, 0);
        CandidateProduct sameSub4 = candidate(5, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "115.00", "4.5", false, 0, 0);
        CandidateProduct sameCat = candidate(6, SUB_TRENCH, "Trench", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "Other Brand", "200.00", "4.4", false, 0, 0);
        CandidateProduct complementaryCoBought = candidate(7, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Other Brand", "105.00", "4.9", false, 5, 0);

        ScoringResult result = engine.scoreSimilar(
                source,
                List.of(
                        new CandidateProduct(source, 10, 10),
                        sameSub1, sameSub2, sameSub3, sameSub4, sameCat, complementaryCoBought
                ),
                5
        );

        assertFalse(result.items().stream().anyMatch(i -> i.productId().equals(1)));
        assertEquals(5, result.items().size());
        assertEquals(2, result.items().get(0).productId());
        assertEquals("Similar style", result.items().get(0).reason());

        // Capped at 3 from SUB_COATS when limit >= 4, so product 5 is skipped and products 7 and 6 fill slots 4 & 5.
        List<Integer> ids = result.items().stream().map(ScoredCandidate::productId).toList();
        assertFalse(ids.contains(5));
        assertTrue(ids.contains(7));
        assertTrue(ids.contains(6));

        ScoredCandidate coBoughtItem = result.items().stream()
                .filter(i -> i.productId().equals(7))
                .findFirst()
                .orElseThrow();
        assertEquals(RecommendationStrategy.CO_PURCHASE, coBoughtItem.strategy());
        assertEquals("Frequently bought together", coBoughtItem.reason());
    }

    @Test
    void scoreSimilarAllowsMoreThanThreeFromSameSubcategoryWhenLimitBelowFour() {
        ProductMeta source = meta(1, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "100.00", "4.5", false);
        ScoringResult result = engine.scoreSimilar(
                source,
                List.of(
                        candidate(2, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN, "MA Atelier", "100.00", "4.9", true, 0, 0),
                        candidate(3, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN, "MA Atelier", "100.00", "4.8", true, 0, 0),
                        candidate(4, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN, "MA Atelier", "100.00", "4.7", true, 0, 0)
                ),
                3
        );
        assertEquals(3, result.items().size());
        assertEquals(RecommendationStrategy.SIMILAR, result.feedStrategy());
    }

    @Test
    void scoreSimilarUsesCoPurchaseFeedStrategyAndCapsCoPurchaseBonusAtThirty() {
        ProductMeta source = meta(1, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "Brand A", "100.00", "4.0", false);
        CandidateProduct heavilyCoBought = candidate(2, SUB_TOTES, "Totes", CAT_BAGS, "Bags", DEPT_WOMEN,
                "Brand B", "250.00", "4.0", false, 10, 0);

        ScoringResult result = engine.scoreSimilar(source, List.of(heavilyCoBought), 6);
        assertEquals(RecommendationStrategy.CO_PURCHASE, result.feedStrategy());
        // 12 (same dept) + 30 (capped co-purchase) + 8 (rating * 2) = 50.0
        assertEquals(50.0, result.items().get(0).score(), 0.01);
        assertEquals("Frequently bought together", result.items().get(0).reason());
    }

    @Test
    void scoreForYouUsesColdStartFallbackWhenNoSignalsPresent() {
        CandidateProduct trending1 = candidate(10, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Brand X", "90.00", "4.5", false, 0, 12);
        CandidateProduct trending2 = candidate(11, SUB_TOTES, "Totes", CAT_BAGS, "Bags", DEPT_WOMEN,
                "Brand Y", "120.00", "4.8", true, 0, 5);

        ScoringResult result = engine.scoreForYou(
                List.of(),
                List.of(),
                List.of(trending2, trending1),
                Set.of(),
                2
        );

        assertEquals(RecommendationStrategy.TRENDING_FALLBACK, result.feedStrategy());
        assertEquals(10, result.items().get(0).productId());
        assertEquals("Trending now", result.items().get(0).reason());
        assertEquals(RecommendationStrategy.TRENDING_FALLBACK, result.items().get(0).strategy());
    }

    @Test
    void scoreForYouWeightsSignalsAppliesPriceBandAndBackfillsTrending() {
        ProductMeta wishlistCoat = meta(1, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "100.00", "4.8", true);
        ProductMeta viewedShoe = meta(2, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Other", "300.00", "4.0", false);

        CandidateProduct matchingCoatNearPrice = candidate(10, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "110.00", "4.5", false, 0, 1);
        CandidateProduct matchingCoatFarPrice = candidate(11, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "300.00", "4.5", false, 0, 1);
        CandidateProduct matchingShoe = candidate(12, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Other", "105.00", "4.5", false, 0, 1);
        CandidateProduct excludedProduct = candidate(13, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "100.00", "5.0", true, 0, 50);
        CandidateProduct unrelatedTrending = candidate(14, SUB_TOTES, "Totes", CAT_BAGS, "Bags", DEPT_MEN,
                "Unrelated", "50.00", "4.9", true, 0, 20);

        ScoringResult result = engine.scoreForYou(
                List.of(
                        new WeightedSignal(wishlistCoat, 3.0, SignalOrigin.WISHLIST),
                        new WeightedSignal(viewedShoe, 1.0, SignalOrigin.VIEW)
                ),
                List.of(matchingCoatNearPrice, matchingCoatFarPrice, matchingShoe, excludedProduct),
                List.of(unrelatedTrending, excludedProduct),
                Set.of(13),
                4
        );

        assertEquals(RecommendationStrategy.HYBRID, result.feedStrategy());
        List<Integer> ids = result.items().stream().map(ScoredCandidate::productId).toList();
        assertEquals(List.of(10, 11, 12, 14), ids);
        assertEquals("Because you saved Coats", result.items().get(0).reason());
        assertTrue(result.items().get(0).score() > result.items().get(1).score());
        assertEquals("Trending now", result.items().get(3).reason());
        assertEquals(RecommendationStrategy.TRENDING_FALLBACK, result.items().get(3).strategy());
    }

    @Test
    void scoreBagCrossSellHandlesEmptySeedsAndAppliesCoPurchaseComplementaryAndFreeShippingNudge() {
        ScoringResult empty = engine.scoreBagCrossSell(List.of(), null, new BigDecimal("100.00"), List.of(), 6);
        assertTrue(empty.items().isEmpty());

        ProductMeta bagCoat = meta(1, SUB_COATS, "Coats", CAT_OUTERWEAR, "Outerwear", DEPT_WOMEN,
                "MA Atelier", "60.00", "4.5", false);

        // Gap is 40.00 -> nudge window is [20.00, 60.00]
        CandidateProduct coBought = candidate(2, SUB_TOTES, "Totes", CAT_BAGS, "Bags", DEPT_WOMEN,
                "Other", "90.00", "4.5", false, 3, 0);
        CandidateProduct complementaryWithNudge = candidate(3, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Other", "40.00", "4.5", false, 0, 0);
        CandidateProduct complementaryNoNudge = candidate(4, SUB_BOOTS, "Boots", CAT_SHOES, "Shoes", DEPT_WOMEN,
                "Other", "120.00", "4.5", false, 0, 0);
        CandidateProduct trendingOnly = candidate(5, SUB_TOTES, "Totes", CAT_BAGS, "Bags", DEPT_MEN,
                "Brand Z", "200.00", "4.5", false, 0, 8);

        ScoringResult result = engine.scoreBagCrossSell(
                List.of(bagCoat),
                new BigDecimal("60.00"),
                new BigDecimal("100.00"),
                List.of(new CandidateProduct(bagCoat, 10, 10), trendingOnly, complementaryNoNudge, complementaryWithNudge, coBought),
                4
        );

        List<Integer> ids = result.items().stream().map(ScoredCandidate::productId).toList();
        assertEquals(List.of(2, 3, 4, 5), ids);
        assertEquals(RecommendationStrategy.CO_PURCHASE, result.feedStrategy());
        assertEquals("Often paired with your bag", result.items().get(0).reason());
        assertEquals("Complete your look", result.items().get(1).reason());
        assertEquals(8.0, result.items().get(1).score() - result.items().get(2).score(), 0.01);
        assertEquals("Trending now", result.items().get(3).reason());

        // When subtotal already meets free-shipping threshold, nudge bonus must not apply.
        ScoringResult noNudge = engine.scoreBagCrossSell(
                List.of(bagCoat),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                List.of(complementaryWithNudge, complementaryNoNudge),
                2
        );
        assertEquals(noNudge.items().get(0).score(), noNudge.items().get(1).score(), 0.01);
    }

    private static ProductMeta meta(
            int id,
            UUID subcatId,
            String subcatName,
            UUID catId,
            String catName,
            UUID deptId,
            String brand,
            String price,
            String rating,
            boolean featured
    ) {
        return new ProductMeta(
                id,
                subcatId,
                subcatName,
                catId,
                catName,
                deptId,
                brand,
                new BigDecimal(price),
                new BigDecimal(rating),
                featured,
                Instant.parse("2026-12-01T00:00:00Z")
        );
    }

    private static CandidateProduct candidate(
            int id,
            UUID subcatId,
            String subcatName,
            UUID catId,
            String catName,
            UUID deptId,
            String brand,
            String price,
            String rating,
            boolean featured,
            long coPurchaseCount,
            long sales30d
    ) {
        return new CandidateProduct(
                meta(id, subcatId, subcatName, catId, catName, deptId, brand, price, rating, featured),
                coPurchaseCount,
                sales30d
        );
    }
}
