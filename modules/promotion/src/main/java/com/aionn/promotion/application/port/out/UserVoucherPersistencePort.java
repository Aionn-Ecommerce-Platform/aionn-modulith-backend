package com.aionn.promotion.application.port.out;

import com.aionn.promotion.domain.model.UserVoucher;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserVoucherPersistencePort {

    UserVoucher save(UserVoucher userVoucher);

    Optional<UserVoucher> findById(String userVoucherId);

    Optional<UserVoucher> findByIdForUpdate(String userVoucherId);

    Optional<UserVoucher> findByUserAndCode(String userId, String voucherCode);

    Optional<UserVoucher> findByUserAndCodeForUpdate(String userId, String voucherCode);

    Optional<UserVoucher> findByUserAndCodeAndEntitlement(String userId, String voucherCode, String entitlementKey);

    Optional<UserVoucher> findByReservedOrderId(String orderId);

    Optional<UserVoucher> findByReservedOrderIdForUpdate(String orderId);

    List<UserVoucher> findAllByReservedOrderIdForUpdate(String orderId);

    long countByUserAndCampaign(String userId, String campaignId);

    long countByUserClaimedSince(String userId, Instant since);

    long countActiveByUser(String userId, java.time.Instant now);

    /** Serializes limit checks for one user across concurrent claims. */
    void lockUserClaim(String userId);

    List<UserVoucher> findByUser(String userId, int limit);

    List<UserVoucher> searchByUser(String userId, List<String> statuses, int page, int limit);

    long countSearchByUser(String userId, List<String> statuses);

    List<UserVoucher> findExpiredReservations(Instant now, int limit);
}
