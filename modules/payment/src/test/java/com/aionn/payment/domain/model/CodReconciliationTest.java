package com.aionn.payment.domain.model;

import com.aionn.payment.domain.valueobject.CodReconciliationStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class CodReconciliationTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);

    private static CodReconciliation pending() {
        return CodReconciliation.pending("COD_1", "ORDER_1", "SHIP_1", "M_1",
                "TRACK_1", BigDecimal.valueOf(100_000), "VND", CLOCK);
    }

    @Test
    void pendingStartsUncollected() {
        CodReconciliation cod = pending();

        assertThat(cod.getStatus()).isEqualTo(CodReconciliationStatus.PENDING);
        assertThat(cod.getCollectedAmount()).isNull();
        assertThat(cod.getCarrierFee()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(cod.getNetAmount()).isNull();
        assertThat(cod.getCreatedAt()).isEqualTo(CLOCK.instant());
    }

    @Test
    void reconcileMarksRemittedWhenCollectedCoversExpected() {
        CodReconciliation cod = pending();

        cod.reconcile(BigDecimal.valueOf(100_000), BigDecimal.valueOf(5_000), "REF_1", "ok", CLOCK);

        assertThat(cod.getStatus()).isEqualTo(CodReconciliationStatus.REMITTED);
        assertThat(cod.getNetAmount()).isEqualByComparingTo(BigDecimal.valueOf(95_000));
        assertThat(cod.getRemittanceRef()).isEqualTo("REF_1");
        assertThat(cod.getRemittedAt()).isEqualTo(CLOCK.instant());
    }

    @Test
    void reconcileMarksMismatchWhenCollectedIsShort() {
        CodReconciliation cod = pending();

        cod.reconcile(BigDecimal.valueOf(80_000), null, "REF_1", "short", CLOCK);

        assertThat(cod.getStatus()).isEqualTo(CodReconciliationStatus.MISMATCH);
        assertThat(cod.getCarrierFee()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(cod.getNetAmount()).isEqualByComparingTo(BigDecimal.valueOf(80_000));
    }

    @Test
    void reconcileMarksMismatchWhenNothingCollected() {
        CodReconciliation cod = pending();

        cod.reconcile(null, BigDecimal.TEN, null, "missing", CLOCK);

        assertThat(cod.getStatus()).isEqualTo(CodReconciliationStatus.MISMATCH);
        assertThat(cod.getNetAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
