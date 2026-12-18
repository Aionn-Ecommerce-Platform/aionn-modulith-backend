package com.aionn.recommendation.infrastructure.scheduling;

import com.aionn.recommendation.application.port.out.observability.RecommendationMetricsPort;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;










@Slf4j
final class JobRunMetrics {

    private final RecommendationMetricsPort metrics;
    private final String jobName;
    private final long startedAtNanos;

    private JobRunMetrics(RecommendationMetricsPort metrics, String jobName, long startedAtNanos) {
        this.metrics = metrics;
        this.jobName = jobName;
        this.startedAtNanos = startedAtNanos;
    }

    static JobRunMetrics start(RecommendationMetricsPort metrics, String jobName) {
        return new JobRunMetrics(metrics, jobName, System.nanoTime());
    }

    void succeeded() {
        recordOutcome(true);
    }

    void failed() {
        recordOutcome(false);
    }

    private void recordOutcome(boolean success) {
        long elapsedMillis = Duration.ofNanos(System.nanoTime() - startedAtNanos).toMillis();
        try {
            metrics.recordSchedulerExecution(jobName, elapsedMillis, success);
        } catch (RuntimeException exception) {
            // Observability must never alter scheduler control flow or hide the original job failure.
            log.warn("Could not record recommendation scheduler metrics for {}", jobName, exception);
        }
    }
}
