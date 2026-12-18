package com.aionn.recommendation.application.policy;

import com.aionn.recommendation.domain.valueobject.InteractionType;
import com.aionn.recommendation.domain.valueobject.InteractionWeight;





public interface InteractionWeightPolicy {

    InteractionWeight weightFor(InteractionType type);
}
