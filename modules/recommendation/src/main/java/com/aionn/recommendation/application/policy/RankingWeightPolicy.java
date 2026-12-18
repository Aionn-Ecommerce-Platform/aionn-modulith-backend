package com.aionn.recommendation.application.policy;

import java.math.BigDecimal;





public interface RankingWeightPolicy {

    BigDecimal collaborativeWeight();

    BigDecimal contentWeight();

    BigDecimal popularityWeight();

    BigDecimal categoryAffinityWeight();

    BigDecimal brandAffinityWeight();

    BigDecimal priceFitWeight();






    int candidateOverFetchFactor();

    int maxCandidates();
}
