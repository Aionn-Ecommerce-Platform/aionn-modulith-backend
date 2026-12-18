package com.aionn.recommendation.application.policy;

import java.math.BigDecimal;





public interface RecommendationServingPolicy {


    int seedLookbackDays();


    int seedLimit();


    int maxPageSize();


    BigDecimal maxFlashSaleShare();


    int categoryCandidateOvershoot();
}
