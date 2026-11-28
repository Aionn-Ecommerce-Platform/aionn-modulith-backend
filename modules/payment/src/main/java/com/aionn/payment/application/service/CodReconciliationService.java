package com.aionn.payment.application.service;

import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.payment.application.dto.payout.result.CodReconciliationResult;
import com.aionn.payment.application.port.out.CodReconciliationPersistencePort;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.CodReconciliation;
import com.aionn.payment.domain.valueobject.CodReconciliationStatus;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CodReconciliationService {

    private final CodReconciliationPersistencePort codRepo;
    private final OrderQueryPort orderQueryPort;
    private final SettlementService settlementService;
    private final Clock clock;

    public void registerShipment(String shipmentId, String orderId, String trackingCode) {
        if (orderId == null || orderId.isBlank()) return;
        if (codRepo.findByOrderId(orderId).isPresent()) return;
        OrderQueryPort.OrderSummary order = orderQueryPort.findOrderSummary(orderId).orElse(null);
        if (order == null || !isCod(order)) return;
        CodReconciliation cod = CodReconciliation.pending(
                "COD_" + IdGenerator.ulid(), orderId, shipmentId, order.merchantId(),
                trackingCode, order.totalAmount(), order.currency(), clock);
        codRepo.save(cod);
        log.info("COD pending created for order {} shipment {} amount {}",
                orderId, shipmentId, order.totalAmount());
    }

    public CodReconciliationResult reconcile(String codId, BigDecimal collectedAmount,
            BigDecimal carrierFee, String remittanceRef, String note) {
        CodReconciliation cod = codRepo.findById(codId)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        cod.reconcile(collectedAmount, carrierFee, remittanceRef, note, clock);
        CodReconciliation saved = codRepo.save(cod);
        if (saved.getStatus() == CodReconciliationStatus.REMITTED) {
            settlementService.releaseCod(saved.getOrderId());
        }
        return toResult(saved);
    }

    @Transactional(readOnly = true)
    public List<CodReconciliationResult> list(String status) {
        List<CodReconciliation> rows = status == null || status.isBlank()
                ? codRepo.findAll()
                : codRepo.findByStatus(status.toUpperCase());
        return rows.stream().map(CodReconciliationService::toResult).toList();
    }

    private static boolean isCod(OrderQueryPort.OrderSummary order) {
        return order.paymentMethodId() != null
                && "COD".equalsIgnoreCase(order.paymentMethodId());
    }

    private static CodReconciliationResult toResult(CodReconciliation c) {
        return new CodReconciliationResult(
                c.getCodId(), c.getOrderId(), c.getShipmentId(), c.getMerchantId(),
                c.getTrackingCode(), c.getExpectedAmount(), c.getCollectedAmount(),
                c.getCarrierFee(), c.getNetAmount(), c.getCurrency(), c.getStatus().name(),
                c.getRemittanceRef(), c.getNote(), c.getRemittedAt(), c.getCreatedAt(), c.getUpdatedAt());
    }
}
