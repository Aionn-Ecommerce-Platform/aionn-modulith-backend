package com.aionn.payment.infrastructure.integration.ucp;

import com.aionn.contracts.port.payment.SavedPaymentMethodQueryPort;
import com.aionn.payment.application.service.PaymentMethodService;
import com.aionn.payment.domain.model.PaymentMethod;
import com.aionn.payment.domain.valueobject.PaymentMethodStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SavedPaymentMethodQueryAdapter implements SavedPaymentMethodQueryPort {

    private final PaymentMethodService paymentMethodService;

    @Override
    @Transactional(readOnly = true)
    public List<SavedPaymentMethod> listVerifiedForUser(String userId) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        return paymentMethodService.listMine(userId).stream()
                .filter(method -> method.getStatus() == PaymentMethodStatus.VERIFIED)
                .map(SavedPaymentMethodQueryAdapter::toView)
                .toList();
    }

    private static SavedPaymentMethod toView(PaymentMethod method) {
        return new SavedPaymentMethod(
                method.getMethodId(),
                method.getProvider(),
                method.getLast4Digits(),
                method.getStatus().name(),
                method.getVerifiedAt());
    }
}
