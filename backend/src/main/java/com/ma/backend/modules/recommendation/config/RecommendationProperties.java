package com.ma.backend.modules.recommendation.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.recommendations")
public class RecommendationProperties {

    private int maxViewsPerUser = 100;
    private int eventRateLimitPerMinute = 120;
    private int candidatePoolLimit = 500;
    private int signalWindowDays = 90;
    private int recentPurchaseExclusionDays = 30;
    private int salesWindowDays = 30;
    private int signalSourceLimit = 20;

    private SimilarWeights similar = new SimilarWeights();
    private ForYouWeights forYou = new ForYouWeights();
    private BagCrossSellWeights bagCrossSell = new BagCrossSellWeights();
    private CacheSettings cache = new CacheSettings();

    @Getter
    @Setter
    public static class SimilarWeights {
        private double sameSubcategory = 40.0;
        private double sameCategory = 22.0;
        private double sameDepartment = 12.0;
        private double sameBrand = 15.0;
        private double priceProximityBonus = 15.0;
        private double priceProximityRatio = 0.30;
        private double coPurchasePerOrder = 10.0;
        private double coPurchaseMax = 30.0;
        private double ratingMultiplier = 2.0;
        private double featuredBoost = 3.0;
        private int diversityMinLimit = 4;
        private int maxPerSubcategory = 3;
    }

    @Getter
    @Setter
    public static class ForYouWeights {
        private double orderSignal = 5.0;
        private double cartSignal = 4.0;
        private double wishlistSignal = 3.0;
        private double viewRecent = 2.0;
        private double viewMid = 1.0;
        private double viewOld = 0.5;
        private double guestRecentView = 2.0;
        private double subcategoryMultiplier = 1.0;
        private double categoryMultiplier = 0.6;
        private double departmentMultiplier = 0.3;
        private double brandMultiplier = 0.5;
        private double affinityScale = 40.0;
        private double priceBandBonus = 10.0;
        private double priceBandRatio = 0.35;
        private double salesPerUnit = 2.0;
        private double salesMax = 20.0;
        private double ratingMultiplier = 2.0;
        private double featuredBoost = 3.0;
    }

    @Getter
    @Setter
    public static class BagCrossSellWeights {
        private double coPurchasePerOrder = 12.0;
        private double coPurchaseMax = 35.0;
        private double complementaryCategory = 28.0;
        private double sameBrand = 10.0;
        private double freeShippingNudge = 8.0;
        private double freeShippingMinGapRatio = 0.5;
        private double freeShippingMaxGapRatio = 1.5;
        private double salesPerUnit = 2.0;
        private double salesMax = 20.0;
        private double ratingMultiplier = 2.0;
        private double featuredBoost = 3.0;
    }

    @Getter
    @Setter
    public static class CacheSettings {
        private long similarTtlSeconds = 300;
        private long similarMaxSize = 500;
        private long trendingTtlSeconds = 300;
        private long trendingMaxSize = 50;
        private long forYouTtlSeconds = 60;
        private long forYouMaxSize = 1000;
    }
}
