package com.aionn.recommendation.infrastructure.config.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;









@Validated
@ConfigurationProperties(prefix = "recommendation.cold-start")
public record RecommendationColdStartProperties(
        @Min(1) @Max(1000) @DefaultValue("1") int contentOnlyThreshold,
        @Min(1) @Max(1000) @DefaultValue("5") int fullHybridThreshold) {
}
