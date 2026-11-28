package com.aionn.payment.application.service;

import java.util.List;

import com.aionn.payment.application.port.out.MerchantBalancePersistencePort;
import com.aionn.payment.application.port.out.SettlementLedgerPersistencePort;
import com.aionn.payment.application.policy.PaymentSettlementPolicy;
import com.aionn.payment.domain.model.MerchantBalance;
import com.aionn.payment.domain.model.SettlementLedgerEntry;
import com.aionn.payment.domain.model.SettlementLedgerEntry.SettlementKind;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.sharedkernel.util.Sha256Hasher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class SettlementService {

    private final MerchantBalancePersistencePort balanceRepo;
    private final SettlementLedgerPersistencePort ledgerRepo;
    private final OrderQueryPort orderQueryPort;
    private final MerchantQueryPort merchantQueryPort;
    private final PaymentSettlementPolicy settlementPolicy;
    private final Clock clock;

    public void onOrderApproved(String orderId, String paymentId) {
        String effectId = effectId("SALE", orderId);
        if (ledgerRepo.existsById(effectId)) return;
        OrderQueryPort.OrderSummary order = orderQueryPort.findOrderSummary(orderId).orElse(null);
        if (order == null) {
            log.warn("Settlement: order {} not found, skipping SALE entry", orderId);
            return;
        }
        BigDecimal rate = merchantQueryPort.findCommissionRate(order.merchantId())
                .orElseGet(settlementPolicy::defaultCommissionRate);
        BigDecimal commission = currencyAmount(order.totalAmount().multiply(rate), order.currency());
        BigDecimal net = currencyAmount(order.totalAmount().subtract(commission), order.currency());

        Instant now = clock.instant();
        MerchantBalance balance = loadOrCreate(order.merchantId(), order.currency(), now);
        if (ledgerRepo.existsById(effectId)) return;
        BigDecimal repaidReceivable = balance.addPendingAfterReceivable(net, now);
        BigDecimal pendingCredit = net.subtract(repaidReceivable);
        balanceRepo.save(balance);

        ledgerRepo.save(new SettlementLedgerEntry(
                effectId,
                order.merchantId(), orderId, paymentId, null,
                SettlementKind.SALE, order.totalAmount(), commission, net,
                pendingCredit, BigDecimal.ZERO, repaidReceivable.negate(),
                order.currency(), null, now));
    }

    public void onOrderCompleted(String orderId) {
        OrderQueryPort.OrderSummary order = orderQueryPort.findOrderSummary(orderId).orElse(null);
        if (order == null) return;
        if (isCod(order)) {
            // COD orders stay pending until the carrier remittance is reconciled.
            return;
        }
        moveToAvailable(orderId, order);
    }

    public void releaseCod(String orderId) {
        OrderQueryPort.OrderSummary order = orderQueryPort.findOrderSummary(orderId).orElse(null);
        if (order == null || !isCod(order)) return;
        moveToAvailable(orderId, order);
    }

    private void moveToAvailable(String orderId, OrderQueryPort.OrderSummary order) {
        String effectId = effectId("MOVE", orderId);
        if (ledgerRepo.existsById(effectId)) return;
        SettlementLedgerEntry sale = findSaleEntry(orderId);
        if (sale == null) return;

        Instant now = clock.instant();
        MerchantBalance balance = balanceRepo.lockForUpdate(order.merchantId(), order.currency())
                .orElse(null);
        if (balance == null) {
            log.warn("Settlement: balance missing for completed order {}", orderId);
            return;
        }
        if (ledgerRepo.existsById(effectId)) return;

        // Pending can already be reduced by refunds issued before completion; move
        // only what this order still contributes so the balance guard cannot reject
        // a legitimate completion.
        List<SettlementLedgerEntry> entries = ledgerRepo.findByOrder(orderId);
        BigDecimal amountToMove = entries.stream()
                .filter(entry -> entry.getKind() == SettlementKind.SALE
                        || entry.getKind() == SettlementKind.REFUND)
                .map(SettlementLedgerEntry::getPendingDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .max(BigDecimal.ZERO);
        if (amountToMove.signum() > 0) {
            balance.moveToAvailable(amountToMove, now);
            balanceRepo.save(balance);
        }

        ledgerRepo.save(new SettlementLedgerEntry(
                effectId,
                order.merchantId(), orderId, sale.getPaymentId(), null,
                SettlementKind.MOVE_AVAILABLE, amountToMove, BigDecimal.ZERO, amountToMove,
                amountToMove.negate(), amountToMove, BigDecimal.ZERO,
                order.currency(), isCod(order) ? "COD reconciled" : null, now));
    }

    private static boolean isCod(OrderQueryPort.OrderSummary order) {
        return order.paymentMethodId() != null
                && "COD".equalsIgnoreCase(order.paymentMethodId());
    }

    public void onPaymentRefunded(String orderId, String paymentId, String refundId,
            BigDecimal refundAmount, String currency) {
        String effectId = effectId("REFUND", refundId);
        if (ledgerRepo.existsById(effectId)) return;
        SettlementLedgerEntry sale = findSaleEntry(orderId);
        if (sale == null) return;
        MerchantBalance balance = balanceRepo.lockForUpdate(sale.getMerchantId(), currency).orElse(null);
        if (balance == null) return;
        if (ledgerRepo.existsById(effectId)) return;

        // Re-read under the merchant-balance lock so concurrent partial refunds allocate
        // against the same cumulative ledger state. Rounding the cumulative target and
        // subtracting what was already allocated guarantees that all parts add up to
        // exactly the sale net amount.
        List<SettlementLedgerEntry> entries = ledgerRepo.findByOrder(orderId);
        sale = entries.stream()
                .filter(entry -> entry.getKind() == SettlementKind.SALE)
                .findFirst()
                .orElse(null);
        if (sale == null || refundAmount == null || refundAmount.signum() <= 0
                || !sale.getCurrency().equals(currency)) {
            return;
        }
        BigDecimal previouslyRefundedGross = entries.stream()
                .filter(entry -> entry.getKind() == SettlementKind.REFUND)
                .map(SettlementLedgerEntry::getGross)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal previouslyAllocatedNet = entries.stream()
                .filter(entry -> entry.getKind() == SettlementKind.REFUND)
                .map(SettlementLedgerEntry::getNet)
                .map(BigDecimal::abs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cumulativeRefund = previouslyRefundedGross.add(refundAmount).min(sale.getGross());
        BigDecimal cumulativeProportion = cumulativeRefund.divide(sale.getGross(), 8, RoundingMode.HALF_UP);
        BigDecimal cumulativeNet = currencyAmount(sale.getNet().multiply(cumulativeProportion), currency);
        BigDecimal netDeduct = cumulativeNet.subtract(previouslyAllocatedNet);
        if (netDeduct.signum() <= 0) return;

        Instant now = clock.instant();
        MerchantBalance.RefundAllocation allocation = balance.allocateRefund(netDeduct, now);
        balanceRepo.save(balance);

        ledgerRepo.save(new SettlementLedgerEntry(
                effectId,
                sale.getMerchantId(), orderId, paymentId, null,
                SettlementKind.REFUND, refundAmount, BigDecimal.ZERO, netDeduct.negate(),
                allocation.pending().negate(), allocation.available().negate(), allocation.receivable(),
                currency, "payment refunded", now));
    }

    private MerchantBalance loadOrCreate(String merchantId, String currency, Instant now) {
        return balanceRepo.createIfAbsentAndLock(merchantId, currency, now);
    }

    private SettlementLedgerEntry findSaleEntry(String orderId) {
        return ledgerRepo.findByOrder(orderId).stream()
                .filter(e -> e.getKind() == SettlementKind.SALE)
                .findFirst()
                .orElse(null);
    }

    private static BigDecimal currencyAmount(BigDecimal amount, String currency) {
        return Money.of(amount, currency).amount();
    }

    private static String effectId(String kind, String businessKey) {
        return "SLE_" + kind + "_" + Sha256Hasher.hexDigest(businessKey).substring(0, 32);
    }
}
