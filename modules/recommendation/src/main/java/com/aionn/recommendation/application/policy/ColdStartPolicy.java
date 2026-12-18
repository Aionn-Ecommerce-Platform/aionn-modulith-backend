package com.aionn.recommendation.application.policy;

import com.aionn.recommendation.domain.model.UserAffinityProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;






@Component
@RequiredArgsConstructor
public class ColdStartPolicy {

    private final ColdStartThresholdPolicy thresholds;
    private final RankingWeightPolicy weights;

    public SignalWeights resolve(UserAffinityProfile profile) {
        if (profile == null || profile.getInteractionCount() < thresholds.contentOnlyThreshold()
                || profile.hasNoSignal()) {
            return SignalWeights.popularityOnly();
        }
        if (profile.getInteractionCount() < thresholds.fullHybridThreshold()) {
            return SignalWeights.withoutCollaborative(
                    weights.contentWeight(), weights.popularityWeight());
        }
        return new SignalWeights(
                weights.collaborativeWeight(), weights.contentWeight(), weights.popularityWeight());
    }


    public SignalWeights forProductSurface() {
        return SignalWeights.withoutContentProfile(
                weights.collaborativeWeight(), weights.popularityWeight());
    }


    public SignalWeights forProductSurfaceWithContent() {
        return SignalWeights.withoutCollaborative(
                weights.contentWeight(), weights.popularityWeight());
    }


    public record SignalWeights(
            BigDecimal collaborative, BigDecimal content, BigDecimal popularity) {

        public static SignalWeights popularityOnly() {
            return new SignalWeights(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE);
        }


        public static SignalWeights trendingWithNewArrivals() {
            return new SignalWeights(BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ONE);
        }

        static SignalWeights withoutCollaborative(BigDecimal content, BigDecimal popularity) {
            return new SignalWeights(BigDecimal.ZERO, content, popularity);
        }

        static SignalWeights withoutContentProfile(BigDecimal collaborative, BigDecimal popularity) {
            return new SignalWeights(collaborative, BigDecimal.ZERO, popularity);
        }

        public boolean usesCollaborative() {
            return collaborative.signum() > 0;
        }

        public boolean usesContent() {
            return content.signum() > 0;
        }

        public boolean isPopularityOnly() {
            return !usesCollaborative() && !usesContent();
        }
    }
}
