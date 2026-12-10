package com.aionn.payment.application.service;

import com.aionn.payment.application.port.out.MerchantBalancePersistencePort;
import com.aionn.payment.application.port.out.MerchantPayoutPersistencePort;
import com.aionn.payment.application.port.out.SettlementLedgerPersistencePort;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.MerchantBalance;
import com.aionn.payment.domain.model.MerchantPayout;
import com.aionn.payment.domain.model.SettlementLedgerEntry;
import com.aionn.payment.domain.model.SettlementLedgerEntry.SettlementKind;
import com.aionn.payment.domain.valueobject.PayoutStatus;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.sharedkernel.util.IdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PayoutService {

        private static final String NO_MERCHANT_FOR_USER = "No merchant for current user";

        private final MerchantBalancePersistencePort balanceRepo;
        private final MerchantPayoutPersistencePort payoutRepo;
        private final SettlementLedgerPersistencePort ledgerRepo;
        private final MerchantQueryPort merchantQueryPort;
        private final Clock clock;

        public MerchantPayout requestPayout(String ownerId, BigDecimal amount, String currency,
                        String bankName, String bankAccountNo, String bankAccountName, String note) {
                if (amount == null || amount.signum() <= 0
                                || currency == null || currency.isBlank()
                                || bankName == null || bankName.isBlank()
                                || bankAccountNo == null || bankAccountNo.isBlank()
                                || bankAccountName == null || bankAccountName.isBlank()) {
                        throw new PaymentException(PaymentErrorCode.INVALID_ARGUMENT,
                                        "Payout amount, currency and bank details are required");
                }
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.METHOD_FORBIDDEN,
                                                NO_MERCHANT_FOR_USER));

                Instant now = clock.instant();
                MerchantBalance balance = balanceRepo.lockForUpdate(merchantId, currency)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_AMOUNT_EXCEEDED,
                                                "No balance available in " + currency));
                balance.debitAvailable(amount, now);
                balanceRepo.save(balance);

                MerchantPayout payout = MerchantPayout.request("PAY_" + IdGenerator.ulid(),
                                merchantId, amount, currency, bankName, bankAccountNo, bankAccountName, note, now);
                MerchantPayout saved = payoutRepo.save(payout);

                ledgerRepo.save(new SettlementLedgerEntry(
                                "SLE_" + IdGenerator.ulid(),
                                merchantId, null, null, saved.getPayoutId(),
                                SettlementKind.PAYOUT_DEBIT, amount, BigDecimal.ZERO, amount.negate(),
                                BigDecimal.ZERO, amount.negate(), BigDecimal.ZERO,
                                currency, "payout requested", now));

                return saved;
        }

        public MerchantPayout markCompleted(String payoutId, String externalRef) {
                MerchantPayout payout = locked(payoutId);
                if (payout.getStatus() == PayoutStatus.COMPLETED) {
                        return payout;
                }
                Instant now = clock.instant();
                payout.markCompleted(externalRef, now);
                return payoutRepo.save(payout);
        }

        public MerchantPayout markFailed(String payoutId, String reason) {
                MerchantPayout payout = locked(payoutId);
                if (payout.getStatus() == PayoutStatus.FAILED) {
                        return payout;
                }
                Instant now = clock.instant();
                payout.markFailed(reason, now);

                MerchantBalance balance = balanceRepo.lockForUpdate(payout.getMerchantId(), payout.getCurrency())
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_INVALID_STATE,
                                                "Balance row missing for failed payout"));
                balance.creditAvailable(payout.getAmount(), now);
                balanceRepo.save(balance);

                ledgerRepo.save(new SettlementLedgerEntry(
                                "SLE_" + IdGenerator.ulid(),
                                payout.getMerchantId(), null, null, payoutId,
                                SettlementKind.PAYOUT_REVERSAL, payout.getAmount(), BigDecimal.ZERO,
                                payout.getAmount(), BigDecimal.ZERO, payout.getAmount(), BigDecimal.ZERO,
                                payout.getCurrency(), "payout failed: " + reason, now));
                return payoutRepo.save(payout);
        }

        public MerchantPayout cancelPayout(String ownerId, String payoutId) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.METHOD_FORBIDDEN,
                                                NO_MERCHANT_FOR_USER));
                MerchantPayout payout = locked(payoutId);
                if (!payout.getMerchantId().equals(merchantId)) {
                        throw new PaymentException(PaymentErrorCode.PAYMENT_FORBIDDEN,
                                        "Payout does not belong to this merchant");
                }
                if (payout.getStatus() == PayoutStatus.CANCELLED) {
                        return payout;
                }

                Instant now = clock.instant();
                payout.cancel();

                MerchantBalance balance = balanceRepo.lockForUpdate(payout.getMerchantId(), payout.getCurrency())
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_INVALID_STATE,
                                                "Balance row missing for cancelled payout"));
                balance.creditAvailable(payout.getAmount(), now);
                balanceRepo.save(balance);

                ledgerRepo.save(new SettlementLedgerEntry(
                                "SLE_" + IdGenerator.ulid(),
                                payout.getMerchantId(), null, null, payoutId,
                                SettlementKind.PAYOUT_REVERSAL, payout.getAmount(), BigDecimal.ZERO,
                                payout.getAmount(), BigDecimal.ZERO, payout.getAmount(), BigDecimal.ZERO,
                                payout.getCurrency(), "payout cancelled by merchant", now));
                return payoutRepo.save(payout);
        }

        @Transactional(readOnly = true)
        public MerchantBalance getBalanceForOwner(String ownerId, String currency) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.METHOD_FORBIDDEN,
                                                NO_MERCHANT_FOR_USER));
                return balanceRepo.find(merchantId, currency)
                                .orElseGet(() -> MerchantBalance.empty(merchantId, currency, clock.instant()));
        }

        @Transactional(readOnly = true)
        public List<MerchantPayout> listForOwner(String ownerId, int limit) {
                String merchantId = merchantQueryPort.findMerchantIdByOwnerId(ownerId)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.METHOD_FORBIDDEN,
                                                NO_MERCHANT_FOR_USER));
                return payoutRepo.findByMerchant(merchantId, limit);
        }

        @Transactional(readOnly = true)
        public List<MerchantPayout> listByStatus(PayoutStatus status, int limit) {
                return payoutRepo.findByStatus(status, limit);
        }

        @Transactional(readOnly = true)
        public com.aionn.payment.application.dto.common.PageResult<MerchantPayout> listByStatus(
                        PayoutStatus status, int page, int size) {
                return listByStatus(status, null, page, size);
        }

        @Transactional(readOnly = true)
        public com.aionn.payment.application.dto.common.PageResult<MerchantPayout> listByStatus(
                        PayoutStatus status, String search, int page, int size) {
                int safePage = Math.max(0, page);
                int safeSize = Math.min(Math.max(1, size), 100);
                String statusFilter = status == null ? null : status.name();
                String term = search == null || search.isBlank() ? null : search.trim();
                List<MerchantPayout> content = payoutRepo.search(statusFilter, term, safePage, safeSize);
                long total = payoutRepo.countSearch(statusFilter, term);
                return new com.aionn.payment.application.dto.common.PageResult<>(
                                content, safePage, safeSize, total);
        }

        @Transactional(readOnly = true)
        public com.aionn.payment.application.dto.payout.result.PayoutStatsResult stats() {
                long pending = payoutRepo.countByStatus(PayoutStatus.PENDING);
                long processing = payoutRepo.countByStatus(PayoutStatus.PROCESSING);
                long completed = payoutRepo.countByStatus(PayoutStatus.COMPLETED);
                long failed = payoutRepo.countByStatus(PayoutStatus.FAILED);
                return new com.aionn.payment.application.dto.payout.result.PayoutStatsResult(
                                payoutRepo.countAll(), pending, processing, completed, failed);
        }

        private MerchantPayout locked(String payoutId) {
                return payoutRepo.findByIdForUpdate(payoutId)
                                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND,
                                                "Payout not found"));
        }
}
