package com.ma.backend.modules.recommendation.service;

import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import com.ma.backend.modules.recommendation.enums.RecommendationStrategy;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.CandidateProduct;
import com.ma.backend.modules.recommendation.repository.RecommendationQueryRepository.ProductMeta;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Component
public class RecommendationScoringEngine {

    private static final String REASON_TRENDING = "Trending now";
    private static final String REASON_STYLE_WITH = "Style with";
    private static final String REASON_COMPLETE_LOOK = "Complete your look";
    private static final String REASON_SIMILAR_STYLE = "Similar style";
    private static final String REASON_CO_PURCHASE = "Frequently bought together";
    private static final String REASON_BAG_CO_PURCHASE = "Often paired with your bag";

    private final RecommendationProperties properties;

    public RecommendationScoringEngine(RecommendationProperties properties) {
        this.properties = properties;
    }

    public ScoringResult scoreSimilar(
            ProductMeta source,
            List<CandidateProduct> candidates,
            int limit
    ) {
        if (source == null || candidates == null || candidates.isEmpty() || limit <= 0) {
            return new ScoringResult(RecommendationStrategy.SIMILAR, List.of());
        }

        RecommendationProperties.SimilarWeights w = properties.getSimilar();
        String sourceBrand = normalizeBrand(source.brand());
        double sourcePrice = toDouble(source.basePrice());

        List<RankedCandidate> ranked = new ArrayList<>();
        for (CandidateProduct candidate : candidates) {
            ProductMeta meta = candidate.meta();
            if (Objects.equals(meta.productId(), source.productId())) {
                continue;
            }

            double taxonomyScore = 0.0;
            String taxonomyReason = null;
            if (Objects.equals(meta.subcategoryId(), source.subcategoryId())) {
                taxonomyScore = w.getSameSubcategory();
                taxonomyReason = REASON_SIMILAR_STYLE;
            } else if (Objects.equals(meta.categoryId(), source.categoryId())) {
                taxonomyScore = w.getSameCategory();
                taxonomyReason = "More in " + safeLabel(meta.categoryName(), "this category");
            } else if (Objects.equals(meta.departmentId(), source.departmentId())) {
                taxonomyScore = w.getSameDepartment();
                taxonomyReason = REASON_STYLE_WITH;
            }

            String candidateBrand = normalizeBrand(meta.brand());
            double brandScore = (!sourceBrand.isEmpty() && sourceBrand.equals(candidateBrand))
                    ? w.getSameBrand()
                    : 0.0;
            String brandReason = brandScore > 0.0
                    ? "More from " + safeLabel(meta.brand(), "this brand")
                    : null;

            double priceScore = isWithinRatio(toDouble(meta.basePrice()), sourcePrice, w.getPriceProximityRatio())
                    ? w.getPriceProximityBonus()
                    : 0.0;

            double coPurchaseScore = candidate.coPurchaseCount() > 0
                    ? Math.min(candidate.coPurchaseCount() * w.getCoPurchasePerOrder(), w.getCoPurchaseMax())
                    : 0.0;

            double qualityScore = toDouble(meta.rating()) * w.getRatingMultiplier()
                    + (meta.featured() ? w.getFeaturedBoost() : 0.0);

            double similarityTotal = taxonomyScore + brandScore + priceScore + coPurchaseScore;
            double totalScore = similarityTotal + qualityScore;

            String reason;
            RecommendationStrategy strategy;
            if (similarityTotal == 0.0) {
                reason = REASON_TRENDING;
                strategy = RecommendationStrategy.TRENDING_FALLBACK;
            } else {
                // Highest-scoring reason-producing signal wins; ties break co-purchase > taxonomy > brand.
                if (coPurchaseScore > 0.0
                        && coPurchaseScore >= taxonomyScore
                        && coPurchaseScore >= brandScore) {
                    reason = REASON_CO_PURCHASE;
                    strategy = RecommendationStrategy.CO_PURCHASE;
                } else if (taxonomyScore > 0.0 && taxonomyScore >= brandScore) {
                    reason = taxonomyReason;
                    strategy = RecommendationStrategy.SIMILAR;
                } else if (brandScore > 0.0) {
                    reason = brandReason;
                    strategy = RecommendationStrategy.SIMILAR;
                } else {
                    reason = REASON_STYLE_WITH;
                    strategy = RecommendationStrategy.SIMILAR;
                }
            }

            ranked.add(new RankedCandidate(
                    candidate,
                    new ScoredCandidate(meta.productId(), roundScore(totalScore), reason, strategy),
                    similarityTotal > 0.0
            ));
        }

        ranked.sort(Comparator
                .comparingDouble((RankedCandidate r) -> r.scored().score()).reversed()
                .thenComparing(r -> toDouble(r.candidate().meta().rating()), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().createdAt(), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().productId()));

        boolean applyDiversityCap = limit >= w.getDiversityMinLimit() && w.getMaxPerSubcategory() > 0;
        Map<UUID, Integer> subcategoryCounts = new HashMap<>();
        List<ScoredCandidate> selected = new ArrayList<>(limit);
        for (RankedCandidate item : ranked) {
            if (selected.size() >= limit) {
                break;
            }
            if (applyDiversityCap) {
                UUID subcatId = item.candidate().meta().subcategoryId();
                int current = subcategoryCounts.getOrDefault(subcatId, 0);
                if (current >= w.getMaxPerSubcategory()) {
                    continue;
                }
                subcategoryCounts.put(subcatId, current + 1);
            }
            selected.add(item.scored());
        }

        RecommendationStrategy feedStrategy = resolveSimilarFeedStrategy(selected);
        return new ScoringResult(feedStrategy, selected);
    }

    public ScoringResult scoreForYou(
            List<WeightedSignal> signals,
            List<CandidateProduct> candidates,
            List<CandidateProduct> trendingCandidates,
            Set<Integer> excludeIds,
            int limit
    ) {
        if (limit <= 0) {
            return new ScoringResult(RecommendationStrategy.TRENDING_FALLBACK, List.of());
        }

        Set<Integer> excluded = excludeIds != null ? new HashSet<>(excludeIds) : new HashSet<>();
        RecommendationProperties.ForYouWeights w = properties.getForYou();

        if (signals == null || signals.isEmpty()) {
            List<ScoredCandidate> fallback = buildTrendingBackfill(
                    trendingCandidates,
                    excluded,
                    new HashSet<>(),
                    limit,
                    w.getSalesPerUnit(),
                    w.getSalesMax(),
                    w.getRatingMultiplier(),
                    w.getFeaturedBoost()
            );
            return new ScoringResult(RecommendationStrategy.TRENDING_FALLBACK, fallback);
        }

        AffinityProfile profile = AffinityProfile.fromSignals(signals);
        List<RankedCandidate> personalized = new ArrayList<>();

        if (candidates != null && profile.totalWeight > 0.0) {
            for (CandidateProduct candidate : candidates) {
                ProductMeta meta = candidate.meta();
                if (excluded.contains(meta.productId())) {
                    continue;
                }

                double subcatContribution = profile.subcatWeights.getOrDefault(meta.subcategoryId(), 0.0)
                        / profile.totalWeight * w.getSubcategoryMultiplier();
                double catContribution = profile.catWeights.getOrDefault(meta.categoryId(), 0.0)
                        / profile.totalWeight * w.getCategoryMultiplier();
                double deptContribution = profile.deptWeights.getOrDefault(meta.departmentId(), 0.0)
                        / profile.totalWeight * w.getDepartmentMultiplier();
                String normBrand = normalizeBrand(meta.brand());
                double brandContribution = normBrand.isEmpty()
                        ? 0.0
                        : profile.brandWeights.getOrDefault(normBrand, 0.0)
                                / profile.totalWeight * w.getBrandMultiplier();

                double rawAffinity = subcatContribution + catContribution + deptContribution + brandContribution;
                if (rawAffinity <= 0.0) {
                    continue;
                }

                double affinityScore = rawAffinity * w.getAffinityScale();
                double priceBandBonus = isWithinRatio(
                        toDouble(meta.basePrice()),
                        profile.weightedMedianPrice,
                        w.getPriceBandRatio()
                ) ? w.getPriceBandBonus() : 0.0;
                double popularityBoost = computePopularityBoost(
                        candidate,
                        w.getSalesPerUnit(),
                        w.getSalesMax(),
                        w.getRatingMultiplier(),
                        w.getFeaturedBoost()
                );

                String reason = resolveForYouReason(
                        profile,
                        meta,
                        normBrand,
                        subcatContribution,
                        catContribution,
                        deptContribution,
                        brandContribution
                );

                double totalScore = affinityScore + priceBandBonus + popularityBoost;
                personalized.add(new RankedCandidate(
                        candidate,
                        new ScoredCandidate(
                                meta.productId(),
                                roundScore(totalScore),
                                reason,
                                RecommendationStrategy.HYBRID
                        ),
                        true
                ));
            }
        }

        personalized.sort(Comparator
                .comparingDouble((RankedCandidate r) -> r.scored().score()).reversed()
                .thenComparing(r -> r.candidate().sales30d(), Comparator.reverseOrder())
                .thenComparing(r -> toDouble(r.candidate().meta().rating()), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().createdAt(), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().productId()));

        List<ScoredCandidate> selected = new ArrayList<>(limit);
        Set<Integer> selectedIds = new LinkedHashSet<>();
        for (RankedCandidate item : personalized) {
            if (selected.size() >= limit) {
                break;
            }
            selected.add(item.scored());
            selectedIds.add(item.scored().productId());
        }

        if (selected.size() < limit) {
            int remaining = limit - selected.size();
            List<ScoredCandidate> backfill = buildTrendingBackfill(
                    trendingCandidates,
                    excluded,
                    selectedIds,
                    remaining,
                    w.getSalesPerUnit(),
                    w.getSalesMax(),
                    w.getRatingMultiplier(),
                    w.getFeaturedBoost()
            );
            selected.addAll(backfill);
        }

        boolean hasPersonalized = selected.stream()
                .anyMatch(item -> item.strategy() == RecommendationStrategy.HYBRID);
        RecommendationStrategy feedStrategy = hasPersonalized
                ? RecommendationStrategy.HYBRID
                : RecommendationStrategy.TRENDING_FALLBACK;
        return new ScoringResult(feedStrategy, selected);
    }

    public ScoringResult scoreBagCrossSell(
            List<ProductMeta> seedProducts,
            BigDecimal authenticatedCartSubtotal,
            BigDecimal freeShippingThreshold,
            List<CandidateProduct> candidates,
            int limit
    ) {
        if (seedProducts == null || seedProducts.isEmpty() || candidates == null || candidates.isEmpty() || limit <= 0) {
            return new ScoringResult(RecommendationStrategy.COMPLEMENTARY, List.of());
        }

        RecommendationProperties.BagCrossSellWeights w = properties.getBagCrossSell();

        Set<Integer> seedIds = new HashSet<>();
        Set<UUID> seedDepartmentIds = new HashSet<>();
        Set<UUID> seedCategoryIds = new HashSet<>();
        Set<String> seedBrands = new HashSet<>();
        for (ProductMeta seed : seedProducts) {
            seedIds.add(seed.productId());
            seedDepartmentIds.add(seed.departmentId());
            seedCategoryIds.add(seed.categoryId());
            String normBrand = normalizeBrand(seed.brand());
            if (!normBrand.isEmpty()) {
                seedBrands.add(normBrand);
            }
        }

        boolean nudgeEligible = authenticatedCartSubtotal != null
                && authenticatedCartSubtotal.compareTo(BigDecimal.ZERO) > 0
                && freeShippingThreshold != null
                && authenticatedCartSubtotal.compareTo(freeShippingThreshold) < 0;
        double shippingGap = nudgeEligible
                ? freeShippingThreshold.subtract(authenticatedCartSubtotal).doubleValue()
                : 0.0;
        double nudgeMinPrice = shippingGap * w.getFreeShippingMinGapRatio();
        double nudgeMaxPrice = shippingGap * w.getFreeShippingMaxGapRatio();

        List<RankedCandidate> signalItems = new ArrayList<>();
        List<RankedCandidate> fallbackItems = new ArrayList<>();

        for (CandidateProduct candidate : candidates) {
            ProductMeta meta = candidate.meta();
            if (seedIds.contains(meta.productId())) {
                continue;
            }

            double coPurchaseScore = candidate.coPurchaseCount() > 0
                    ? Math.min(candidate.coPurchaseCount() * w.getCoPurchasePerOrder(), w.getCoPurchaseMax())
                    : 0.0;
            double complementaryScore = (seedDepartmentIds.contains(meta.departmentId())
                    && !seedCategoryIds.contains(meta.categoryId()))
                    ? w.getComplementaryCategory()
                    : 0.0;
            String candidateBrand = normalizeBrand(meta.brand());
            double brandScore = (!candidateBrand.isEmpty() && seedBrands.contains(candidateBrand))
                    ? w.getSameBrand()
                    : 0.0;
            double candidatePrice = toDouble(meta.basePrice());
            double shippingNudgeScore = (nudgeEligible
                    && candidatePrice >= nudgeMinPrice
                    && candidatePrice <= nudgeMaxPrice)
                    ? w.getFreeShippingNudge()
                    : 0.0;
            double qualityScore = toDouble(meta.rating()) * w.getRatingMultiplier()
                    + (meta.featured() ? w.getFeaturedBoost() : 0.0);

            double signalScore = coPurchaseScore + complementaryScore + brandScore + shippingNudgeScore;
            if (signalScore > 0.0) {
                String reason;
                RecommendationStrategy strategy;
                if (coPurchaseScore > 0.0
                        && coPurchaseScore >= complementaryScore
                        && coPurchaseScore >= brandScore) {
                    reason = REASON_BAG_CO_PURCHASE;
                    strategy = RecommendationStrategy.CO_PURCHASE;
                } else if (complementaryScore > 0.0) {
                    reason = REASON_COMPLETE_LOOK;
                    strategy = RecommendationStrategy.COMPLEMENTARY;
                } else if (brandScore > 0.0) {
                    reason = "More from " + safeLabel(meta.brand(), "this brand");
                    strategy = RecommendationStrategy.COMPLEMENTARY;
                } else {
                    reason = REASON_COMPLETE_LOOK;
                    strategy = RecommendationStrategy.COMPLEMENTARY;
                }

                signalItems.add(new RankedCandidate(
                        candidate,
                        new ScoredCandidate(
                                meta.productId(),
                                roundScore(signalScore + qualityScore),
                                reason,
                                strategy
                        ),
                        true
                ));
            } else {
                double trendingScore = computePopularityBoost(
                        candidate,
                        w.getSalesPerUnit(),
                        w.getSalesMax(),
                        w.getRatingMultiplier(),
                        w.getFeaturedBoost()
                );
                fallbackItems.add(new RankedCandidate(
                        candidate,
                        new ScoredCandidate(
                                meta.productId(),
                                roundScore(trendingScore),
                                REASON_TRENDING,
                                RecommendationStrategy.TRENDING_FALLBACK
                        ),
                        false
                ));
            }
        }

        signalItems.sort(Comparator
                .comparingDouble((RankedCandidate r) -> r.scored().score()).reversed()
                .thenComparing(r -> r.candidate().sales30d(), Comparator.reverseOrder())
                .thenComparing(r -> toDouble(r.candidate().meta().rating()), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().createdAt(), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().productId()));

        fallbackItems.sort(Comparator
                .comparing((RankedCandidate r) -> r.candidate().sales30d(), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().featured(), Comparator.reverseOrder())
                .thenComparing(r -> toDouble(r.candidate().meta().rating()), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().createdAt(), Comparator.reverseOrder())
                .thenComparing(r -> r.candidate().meta().productId()));

        List<ScoredCandidate> selected = new ArrayList<>(limit);
        for (RankedCandidate item : signalItems) {
            if (selected.size() >= limit) {
                break;
            }
            selected.add(item.scored());
        }
        for (RankedCandidate item : fallbackItems) {
            if (selected.size() >= limit) {
                break;
            }
            selected.add(item.scored());
        }

        RecommendationStrategy feedStrategy = resolveBagFeedStrategy(selected);
        return new ScoringResult(feedStrategy, selected);
    }

    private List<ScoredCandidate> buildTrendingBackfill(
            List<CandidateProduct> trendingCandidates,
            Set<Integer> excluded,
            Set<Integer> alreadySelected,
            int limit,
            double salesPerUnit,
            double salesMax,
            double ratingMultiplier,
            double featuredBoost
    ) {
        if (trendingCandidates == null || trendingCandidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<CandidateProduct> ordered = trendingCandidates.stream()
                .filter(c -> !excluded.contains(c.meta().productId()))
                .filter(c -> !alreadySelected.contains(c.meta().productId()))
                .sorted(Comparator
                        .comparingLong(CandidateProduct::sales30d).reversed()
                        .thenComparing(c -> c.meta().featured(), Comparator.reverseOrder())
                        .thenComparing(c -> toDouble(c.meta().rating()), Comparator.reverseOrder())
                        .thenComparing(c -> c.meta().createdAt(), Comparator.reverseOrder())
                        .thenComparing(c -> c.meta().productId()))
                .limit(limit)
                .toList();

        List<ScoredCandidate> results = new ArrayList<>(ordered.size());
        for (CandidateProduct candidate : ordered) {
            double score = computePopularityBoost(
                    candidate,
                    salesPerUnit,
                    salesMax,
                    ratingMultiplier,
                    featuredBoost
            );
            results.add(new ScoredCandidate(
                    candidate.meta().productId(),
                    roundScore(score),
                    REASON_TRENDING,
                    RecommendationStrategy.TRENDING_FALLBACK
            ));
        }
        return results;
    }

    private double computePopularityBoost(
            CandidateProduct candidate,
            double salesPerUnit,
            double salesMax,
            double ratingMultiplier,
            double featuredBoost
    ) {
        double salesBoost = Math.min(candidate.sales30d() * salesPerUnit, salesMax);
        double ratingBoost = toDouble(candidate.meta().rating()) * ratingMultiplier;
        double featured = candidate.meta().featured() ? featuredBoost : 0.0;
        return salesBoost + ratingBoost + featured;
    }

    private String resolveForYouReason(
            AffinityProfile profile,
            ProductMeta candidate,
            String normBrand,
            double subcatContribution,
            double catContribution,
            double deptContribution,
            double brandContribution
    ) {
        if (brandContribution > 0.0
                && brandContribution >= subcatContribution
                && brandContribution >= catContribution
                && brandContribution >= deptContribution) {
            return "More from " + safeLabel(candidate.brand(), "this brand");
        }

        OriginTracker tracker;
        String label;
        if (subcatContribution >= catContribution && subcatContribution >= deptContribution) {
            tracker = profile.subcatOrigins.get(candidate.subcategoryId());
            label = safeLabel(candidate.subcategoryName(), "this style");
        } else if (catContribution >= deptContribution) {
            tracker = profile.catOrigins.get(candidate.categoryId());
            label = safeLabel(candidate.categoryName(), "this category");
        } else {
            tracker = profile.deptOrigins.get(candidate.departmentId());
            label = "your favorites";
        }

        SignalOrigin origin = tracker != null ? tracker.dominantOrigin() : SignalOrigin.VIEW;
        return switch (origin) {
            case WISHLIST -> "Because you saved " + label;
            case ORDER -> "Based on your recent orders";
            case CART -> "Pairs with your bag";
            case VIEW, RECENT_VIEW -> "Inspired by your recent views";
        };
    }

    private RecommendationStrategy resolveSimilarFeedStrategy(List<ScoredCandidate> selected) {
        if (selected.isEmpty()) {
            return RecommendationStrategy.SIMILAR;
        }
        boolean allFallback = selected.stream()
                .allMatch(item -> item.strategy() == RecommendationStrategy.TRENDING_FALLBACK);
        if (allFallback) {
            return RecommendationStrategy.TRENDING_FALLBACK;
        }
        return selected.get(0).strategy() == RecommendationStrategy.CO_PURCHASE
                ? RecommendationStrategy.CO_PURCHASE
                : RecommendationStrategy.SIMILAR;
    }

    private RecommendationStrategy resolveBagFeedStrategy(List<ScoredCandidate> selected) {
        if (selected.isEmpty()) {
            return RecommendationStrategy.COMPLEMENTARY;
        }
        boolean allFallback = selected.stream()
                .allMatch(item -> item.strategy() == RecommendationStrategy.TRENDING_FALLBACK);
        if (allFallback) {
            return RecommendationStrategy.TRENDING_FALLBACK;
        }
        return selected.get(0).strategy() == RecommendationStrategy.CO_PURCHASE
                ? RecommendationStrategy.CO_PURCHASE
                : RecommendationStrategy.COMPLEMENTARY;
    }

    private static boolean isWithinRatio(double candidateValue, double referenceValue, double maxRatio) {
        if (referenceValue <= 0.0 || candidateValue < 0.0) {
            return false;
        }
        return Math.abs(candidateValue - referenceValue) / referenceValue <= maxRatio;
    }

    private static double toDouble(BigDecimal value) {
        return value != null ? value.doubleValue() : 0.0;
    }

    private static double roundScore(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static String normalizeBrand(String brand) {
        return brand == null ? "" : brand.trim().toLowerCase(Locale.ROOT);
    }

    private static String safeLabel(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private record RankedCandidate(CandidateProduct candidate, ScoredCandidate scored, boolean hasSignal) {
    }

    private static final class OriginTracker {
        private final Map<SignalOrigin, Double> weights = new HashMap<>();

        void add(SignalOrigin origin, double weight) {
            weights.merge(origin, weight, Double::sum);
        }

        SignalOrigin dominantOrigin() {
            return weights.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(SignalOrigin.VIEW);
        }
    }

    private static final class AffinityProfile {
        final Map<UUID, Double> subcatWeights = new HashMap<>();
        final Map<UUID, Double> catWeights = new HashMap<>();
        final Map<UUID, Double> deptWeights = new HashMap<>();
        final Map<String, Double> brandWeights = new HashMap<>();
        final Map<UUID, OriginTracker> subcatOrigins = new HashMap<>();
        final Map<UUID, OriginTracker> catOrigins = new HashMap<>();
        final Map<UUID, OriginTracker> deptOrigins = new HashMap<>();
        final double totalWeight;
        final double weightedMedianPrice;

        private AffinityProfile(double totalWeight, double weightedMedianPrice) {
            this.totalWeight = totalWeight;
            this.weightedMedianPrice = weightedMedianPrice;
        }

        static AffinityProfile fromSignals(List<WeightedSignal> signals) {
            double totalWeight = 0.0;
            List<PriceWeight> pricePoints = new ArrayList<>();
            for (WeightedSignal signal : signals) {
                if (signal.weight() <= 0.0 || signal.meta() == null) {
                    continue;
                }
                totalWeight += signal.weight();
                double price = toDouble(signal.meta().basePrice());
                if (price > 0.0) {
                    pricePoints.add(new PriceWeight(price, signal.weight()));
                }
            }

            double medianPrice = computeWeightedMedian(pricePoints);
            AffinityProfile profile = new AffinityProfile(totalWeight, medianPrice);
            for (WeightedSignal signal : signals) {
                if (signal.weight() <= 0.0 || signal.meta() == null) {
                    continue;
                }
                ProductMeta meta = signal.meta();
                double weight = signal.weight();
                SignalOrigin origin = signal.origin();

                profile.subcatWeights.merge(meta.subcategoryId(), weight, Double::sum);
                profile.catWeights.merge(meta.categoryId(), weight, Double::sum);
                profile.deptWeights.merge(meta.departmentId(), weight, Double::sum);

                profile.subcatOrigins.computeIfAbsent(meta.subcategoryId(), k -> new OriginTracker())
                        .add(origin, weight);
                profile.catOrigins.computeIfAbsent(meta.categoryId(), k -> new OriginTracker())
                        .add(origin, weight);
                profile.deptOrigins.computeIfAbsent(meta.departmentId(), k -> new OriginTracker())
                        .add(origin, weight);

                String normBrand = normalizeBrand(meta.brand());
                if (!normBrand.isEmpty()) {
                    profile.brandWeights.merge(normBrand, weight, Double::sum);
                }
            }
            return profile;
        }

        private static double computeWeightedMedian(List<PriceWeight> pricePoints) {
            if (pricePoints.isEmpty()) {
                return 0.0;
            }
            pricePoints.sort(Comparator.comparingDouble(PriceWeight::price));
            double sum = pricePoints.stream().mapToDouble(PriceWeight::weight).sum();
            double threshold = sum / 2.0;
            double cumulative = 0.0;
            for (PriceWeight point : pricePoints) {
                cumulative += point.weight();
                if (cumulative >= threshold) {
                    return point.price();
                }
            }
            return pricePoints.get(pricePoints.size() - 1).price();
        }
    }

    private record PriceWeight(double price, double weight) {
    }

    public enum SignalOrigin {
        ORDER,
        CART,
        WISHLIST,
        VIEW,
        RECENT_VIEW
    }

    public record WeightedSignal(ProductMeta meta, double weight, SignalOrigin origin) {
    }

    public record ScoredCandidate(
            Integer productId,
            double score,
            String reason,
            RecommendationStrategy strategy
    ) {
    }

    public record ScoringResult(
            RecommendationStrategy feedStrategy,
            List<ScoredCandidate> items
    ) {
    }
}
