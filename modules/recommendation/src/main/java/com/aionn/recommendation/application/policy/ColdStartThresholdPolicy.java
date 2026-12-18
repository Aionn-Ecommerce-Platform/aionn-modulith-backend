package com.aionn.recommendation.application.policy;





public interface ColdStartThresholdPolicy {


    int contentOnlyThreshold();


    int fullHybridThreshold();
}
