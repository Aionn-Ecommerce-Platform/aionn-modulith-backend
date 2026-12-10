package com.aionn.payment.application.service;

import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.dto.payout.result.CodReconciliationStatsResult;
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

    public CodReconciliation reconcile(String codId, BigDecimal collectedAmount,
            BigDecimal carrierFee, String remittanceRef, String note) {
        CodReconciliation cod = codRepo.findById(codId)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
        cod.reconcile(collectedAmount, carrierFee, remittanceRef, note, clock);
        CodReconciliation saved = codRepo.save(cod);
        if (saved.getStatus() == CodReconciliationStatus.REMITTED) {
            settlementService.releaseCod(saved.getOrderId());
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public PageResult<CodReconciliation> listPaged(String status, String search, int page, int size) {
        String filter = blankToNull(status);
        String term = blankToNull(search);
        List<CodReconciliation> rows = codRepo.search(
                filter == null ? null : filter.toUpperCase(), term, page, size);
        long total = codRepo.countSearch(
                filter == null ? null : filter.toUpperCase(), term);
        return new PageResult<>(rows, page, size, total);
    }

    @Transactional(readOnly = true)
    public CodReconciliationStatsResult stats() {
        long pending = codRepo.countByStatus(CodReconciliationStatus.PENDING.name());
        long remitted = codRepo.countByStatus(CodReconciliationStatus.REMITTED.name());
        long mismatch = codRepo.countByStatus(CodReconciliationStatus.MISMATCH.name());
        return new CodReconciliationStatsResult(pending + remitted + mismatch,
                pending, remitted, mismatch);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static boolean isCod(OrderQueryPort.OrderSummary order) {
        return order.paymentMethodId() != null
                && "COD".equalsIgnoreCase(order.paymentMethodId());
    }
}
