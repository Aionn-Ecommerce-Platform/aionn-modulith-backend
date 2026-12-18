package com.aionn.recommendation.infrastructure.persistence;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;








@SpringBootConfiguration
@EnableAutoConfiguration
@EntityScan("com.aionn.recommendation.infrastructure.persistence.entity")
@EnableJpaRepositories("com.aionn.recommendation.infrastructure.persistence.repository")
class RecommendationPersistenceTestApplication {
}
