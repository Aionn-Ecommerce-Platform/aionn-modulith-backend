package com.aionn.payment.infrastructure.integration.ucp;

import com.aionn.contracts.port.payment.SavedPaymentMethodQueryPort;
import com.aionn.payment.application.service.PaymentMethodService;
import com.aionn.payment.domain.model.PaymentMethod;
import com.aionn.payment.domain.valueobject.PaymentMethodStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SavedPaymentMethodQueryAdapterTest {

    @Mock
    private PaymentMethodService paymentMethodService;

    @Test
    void listsOnlyVerifiedMethodsAsSafeViews() {
        Instant now = Instant.parse("2026-10-01T00:00:00Z");
        PaymentMethod verified = new PaymentMethod("method-1", "user-1", "VISA", "4242", "pm_secret",
                PaymentMethodStatus.VERIFIED, now, now, now);
        PaymentMethod linked = new PaymentMethod("method-2", "user-1", "MASTERCARD", "1111", "pm_linked",
                PaymentMethodStatus.LINKED, now, now, null);
        when(paymentMethodService.listMine("user-1")).thenReturn(List.of(verified, linked));
        SavedPaymentMethodQueryAdapter adapter = new SavedPaymentMethodQueryAdapter(paymentMethodService);

        List<SavedPaymentMethodQueryPort.SavedPaymentMethod> result = adapter.listVerifiedForUser("user-1");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).methodId()).isEqualTo("method-1");
        assertThat(result.get(0).provider()).isEqualTo("VISA");
        assertThat(result.get(0).last4Digits()).isEqualTo("4242");
        assertThat(result.get(0).status()).isEqualTo("VERIFIED");
        assertThat(result.get(0).verifiedAt()).isEqualTo(now);
        verify(paymentMethodService).listMine("user-1");
    }

    @Test
    void returnsEmptyForBlankUserWithoutQuerying() {
        SavedPaymentMethodQueryAdapter adapter = new SavedPaymentMethodQueryAdapter(paymentMethodService);

        assertThat(adapter.listVerifiedForUser(" ")).isEmpty();
        verifyNoInteractions(paymentMethodService);
    }
}
