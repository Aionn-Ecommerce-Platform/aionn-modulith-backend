package com.aionn.recommendation.infrastructure.config;

import com.aionn.recommendation.application.policy.ColdStartThresholdPolicy;
import com.aionn.recommendation.application.policy.InteractionWeightPolicy;
import com.aionn.recommendation.application.policy.RankingWeightPolicy;
import com.aionn.recommendation.domain.valueobject.InteractionType;
import com.aionn.recommendation.infrastructure.config.properties.RecommendationColdStartProperties;
import com.aionn.recommendation.infrastructure.config.properties.RecommendationRankingProperties;
import com.aionn.recommendation.infrastructure.config.properties.RecommendationServingProperties;
import com.aionn.recommendation.infrastructure.config.properties.RecommendationWeightProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;










class RecommendationPolicyConfigTest {

    private static final Instant NOW = Instant.parse("2026-09-10T12:00:00Z");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PoliciesUnderTest.class, RecommendationPolicyConfig.class)
            .withInitializer(shippedYaml());

    @Test
    void everyConfiguredRankingWeightReachesThePolicy() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();

            RankingWeightPolicy policy = context.getBean(RankingWeightPolicy.class);
            assertThat(policy.collaborativeWeight()).isEqualByComparingTo("0.50");
            assertThat(policy.contentWeight()).isEqualByComparingTo("0.35");
            assertThat(policy.popularityWeight()).isEqualByComparingTo("0.15");
            assertThat(policy.categoryAffinityWeight()).isEqualByComparingTo("0.45");
            assertThat(policy.brandAffinityWeight()).isEqualByComparingTo("0.35");
            assertThat(policy.priceFitWeight()).isEqualByComparingTo("0.20");
            assertThat(policy.candidateOverFetchFactor()).isEqualTo(3);
            assertThat(policy.maxCandidates()).isEqualTo(200);
        });
    }







    @Test
    void eachSignalTypeGetsItsOwnBaseAndHalfLife() {
        runner.run(context -> {
            InteractionWeightPolicy policy = context.getBean(InteractionWeightPolicy.class);

            assertDecays(policy, InteractionType.VIEW, "1.0", Duration.ofDays(14));
            assertDecays(policy, InteractionType.WISHLIST_ADD, "2.5", Duration.ofDays(30));
            assertDecays(policy, InteractionType.CART_ADD, "4.0", Duration.ofDays(30));
            assertDecays(policy, InteractionType.ORDER_PLACED, "4.0", Duration.ofDays(60));
            assertDecays(policy, InteractionType.PURCHASE, "6.0", Duration.ofDays(180));
        });
    }







    @Test
    void rankingWeightsThatSumToZeroStopTheApplicationFromStarting() {
        runner.withPropertyValues(
                        "RECOMMENDATION_RANKING_COLLABORATIVE_WEIGHT=0",
                        "RECOMMENDATION_RANKING_CONTENT_WEIGHT=0",
                        "RECOMMENDATION_RANKING_POPULARITY_WEIGHT=0")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context).getFailure()
                            .rootCause()
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("must sum to a positive value");
                });
    }







    @Test
    void anInvertedColdStartPairIsClampedRatherThanRejected() {
        ColdStartThresholdPolicy policy = new RecommendationPolicyConfig()
                .coldStartThresholdPolicy(new RecommendationColdStartProperties(10, 3));

        assertThat(policy.contentOnlyThreshold()).isEqualTo(10);
        assertThat(policy.fullHybridThreshold()).isEqualTo(10);
    }

    private static void assertDecays(InteractionWeightPolicy policy, InteractionType type,
            String expectedBase, Duration halfLife) {
        BigDecimal fresh = policy.weightFor(type).decayedAt(NOW, NOW);
        assertThat(fresh)
                .as("%s weight at zero age", type)
                .isEqualByComparingTo(expectedBase);

        BigDecimal aged = policy.weightFor(type).decayedAt(NOW.minus(halfLife), NOW);
        assertThat(aged)
                .as("%s weight after exactly one half-life", type)
                .isEqualByComparingTo(new BigDecimal(expectedBase).divide(BigDecimal.valueOf(2)));
    }






    private static ApplicationContextInitializer<ConfigurableApplicationContext> shippedYaml() {
        return context -> {
            try {
                List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(
                        "application-recommendation.yml",
                        new ClassPathResource("application-recommendation.yml"));
                sources.forEach(source ->
                        context.getEnvironment().getPropertySources().addLast(source));
            } catch (IOException exception) {
                throw new UncheckedIOException(
                        "could not load application-recommendation.yml for the policy test", exception);
            }
        };
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({
            RecommendationColdStartProperties.class,
            RecommendationRankingProperties.class,
            RecommendationServingProperties.class,
            RecommendationWeightProperties.class})
    static class PoliciesUnderTest {
    }
}
