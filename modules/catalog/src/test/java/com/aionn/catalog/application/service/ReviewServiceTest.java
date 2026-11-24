package com.aionn.catalog.application.service;

import com.aionn.catalog.domain.model.ProductVariant;
import java.time.ZoneOffset;

import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.review.command.AdminDeleteReviewCommand;
import com.aionn.catalog.application.dto.review.command.DeleteReviewCommand;
import com.aionn.catalog.application.dto.review.command.HideReviewCommand;
import com.aionn.catalog.application.dto.review.command.MerchantReplyCommand;
import com.aionn.catalog.application.dto.review.command.ReportReviewCommand;
import com.aionn.catalog.application.dto.review.command.RestoreReviewCommand;
import com.aionn.catalog.application.dto.review.command.SubmitReviewCommand;
import com.aionn.catalog.application.dto.review.command.UpdateReviewCommand;
import com.aionn.catalog.application.dto.review.result.RatingSummary;
import com.aionn.catalog.application.dto.review.result.ReviewEligibilityResult;
import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.catalog.domain.model.Product;
import com.aionn.catalog.domain.model.ProductReview;
import com.aionn.catalog.domain.valueobject.ReviewStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final String REVIEW_ID = "01HZREV0000000000000000001";
    private static final String PRODUCT_ID = "01HZPRD0000000000000000001";
    private static final String MERCHANT_ID = "01HZMER0000000000000000001";
    private static final ProductVariant.ParcelDimensions TEST_PARCEL = new ProductVariant.ParcelDimensions(500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5));
    private static final String USER_ID = "user-1";
    private static final String OWNER_ID = "owner-1";
    private static final String ADMIN_ID = "admin-1";
    private static final String ORDER_ID = "order-1";

    @Mock
    private ProductReviewPersistencePort productReviewPersistencePort;
    @Mock
    private ProductPersistencePort productPersistencePort;
    @Mock
    private MerchantPersistencePort merchantPersistencePort;
    @Mock
    private OrderQueryPort orderQueryPort;
    @Mock
    private EventPublisher eventPublisher;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private ReviewService reviewService;

    private Product productWithSku(String skuId) {
        Product p = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        p.categorize(List.of("cat-1"), FIXED);
        p.defineVariant(skuId, Map.of("color", "red"), Money.of(new BigDecimal("10"), "VND"), TEST_PARCEL, FIXED);
        p.pullEvents();
        return p;
    }

    private ProductReview makeReview() {
        ProductReview review = ProductReview.create(REVIEW_ID, PRODUCT_ID, USER_ID, ORDER_ID, "sku-1",
                5, "t", "c", List.of(), FIXED);
        review.pullEvents();
        return review;
    }

    @Test
    void submitRejectsWhenUserAlreadyReviewed() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findReviewablePurchase(USER_ID, ORDER_ID, "sku-1"))
                .thenReturn(Optional.of(reviewablePurchase()));
        when(productReviewPersistencePort.existsByUserIdAndOrderIdAndSkuId(
                USER_ID, ORDER_ID, "sku-1")).thenReturn(true);

        assertThatThrownBy(() -> reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, ORDER_ID, "sku-1", 5, "t", "c", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_ALREADY_EXISTS.getCode());
    }

    @Test
    void submitRejectsWhenProductNotFound() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, ORDER_ID, "sku-1", 5, "t", "c", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_NOT_FOUND.getCode());
    }

    @Test
    void submitRejectsWhenUserNotPurchased() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findLatestReviewablePurchase(USER_ID, List.of("sku-1")))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, null, null, 5, "t", "c", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_NOT_PURCHASED.getCode());
    }

    @Test
    void submitRejectsPartialPurchaseSelector() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));

        assertThatThrownBy(() -> reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, ORDER_ID, null, 5, "t", "c", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());

        assertThatThrownBy(() -> reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, null, "sku-1", 5, "t", "c", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void submitPersistsWhenEligible() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findLatestReviewablePurchase(USER_ID, List.of("sku-1")))
                .thenReturn(Optional.of(reviewablePurchase()));
        when(productReviewPersistencePort.existsByUserIdAndOrderIdAndSkuId(
                USER_ID, ORDER_ID, "sku-1")).thenReturn(false);
        when(productReviewPersistencePort.save(any(ProductReview.class))).thenAnswer(inv -> inv.getArgument(0));

        reviewService.submit(new SubmitReviewCommand(
                USER_ID, PRODUCT_ID, null, null, 5, "t", "c", List.of()));

        verify(productReviewPersistencePort).save(any(ProductReview.class));
        verify(eventPublisher).publish(anyCollection());
    }

    private static OrderQueryPort.ReviewablePurchase reviewablePurchase() {
        return new OrderQueryPort.ReviewablePurchase(ORDER_ID, "sku-1", FIXED.instant());
    }

    @Test
    void updateRejectsWhenNotOwner() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> reviewService.update(new UpdateReviewCommand(
                "other-user", REVIEW_ID, 4, "t2", "c2", List.of())))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_FORBIDDEN.getCode());
    }

    @Test
    void deleteMarksDeletedWhenOwner() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));

        reviewService.delete(new DeleteReviewCommand(USER_ID, REVIEW_ID));

        assertThat(review.getStatus()).isEqualTo(ReviewStatus.DELETED);
        verify(productReviewPersistencePort).save(review);
    }

    @Test
    void merchantReplyRequiresOwnership() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));
        Product product = productWithSku("sku-1");
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(merchantPersistencePort.findByOwnerId("stranger")).thenReturn(Optional.of(
                Merchant.register("other-mer", "stranger", "X", new BigDecimal("0.05"), FIXED)));

        assertThatThrownBy(() -> reviewService.merchantReply(
                new MerchantReplyCommand("stranger", REVIEW_ID, "hi")))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_FORBIDDEN.getCode());
    }

    @Test
    void reportSetsReviewStatusReported() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));
        Product product = productWithSku("sku-1");
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        Merchant merchant = Merchant.register(MERCHANT_ID, OWNER_ID, "Acme", new BigDecimal("0.05"), FIXED);
        when(merchantPersistencePort.findByOwnerId(OWNER_ID)).thenReturn(Optional.of(merchant));
        when(productReviewPersistencePort.save(review)).thenReturn(review);

        reviewService.report(new ReportReviewCommand(OWNER_ID, REVIEW_ID, "abuse"));

        assertThat(review.getStatus()).isEqualTo(ReviewStatus.REPORTED);
    }

    @Test
    void hideChangesStatusToHidden() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));
        when(productReviewPersistencePort.save(review)).thenReturn(review);

        reviewService.hide(new HideReviewCommand(ADMIN_ID, REVIEW_ID));

        assertThat(review.getStatus()).isEqualTo(ReviewStatus.HIDDEN);
    }

    @Test
    void adminDeleteSoftDeletes() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));

        reviewService.adminDelete(new AdminDeleteReviewCommand(ADMIN_ID, REVIEW_ID));

        assertThat(review.getStatus()).isEqualTo(ReviewStatus.DELETED);
        verify(productReviewPersistencePort).save(review);
    }

    @Test
    void restoreRequiresReviewInReportedStatus() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> reviewService.restore(new RestoreReviewCommand(ADMIN_ID, REVIEW_ID)))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_NOT_REPORTED.getCode());
    }

    @Test
    void restoreClearsReportedFields() {
        ProductReview review = makeReview();
        review.report(MERCHANT_ID, "abuse", FIXED);
        review.pullEvents();
        when(productReviewPersistencePort.findById(REVIEW_ID)).thenReturn(Optional.of(review));
        when(productReviewPersistencePort.save(review)).thenReturn(review);

        reviewService.restore(new RestoreReviewCommand(ADMIN_ID, REVIEW_ID));

        assertThat(review.getStatus()).isEqualTo(ReviewStatus.VISIBLE);
    }

    @Test
    void getByProductReturnsPage() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findByProductIdAndStatus(PRODUCT_ID, ReviewStatus.VISIBLE, OffsetPagination.of(0, 20)))
                .thenReturn(List.of(review));
        when(productReviewPersistencePort.countByProductIdAndStatus(PRODUCT_ID, ReviewStatus.VISIBLE)).thenReturn(1L);

        PageResult<ProductReview> page = reviewService.getByProduct(PRODUCT_ID, OffsetPagination.of(0, 20));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).getUserId()).isEqualTo(USER_ID);
        assertThat(page.totalElements()).isEqualTo(1L);
    }

    @Test
    void getMyReviewsReturnsPage() {
        ProductReview review = makeReview();
        when(productReviewPersistencePort.findByUserId(USER_ID, OffsetPagination.of(0, 20)))
                .thenReturn(List.of(review));
        when(productReviewPersistencePort.countByUserId(USER_ID)).thenReturn(1L);

        PageResult<ProductReview> page = reviewService.getMyReviews(USER_ID, OffsetPagination.of(0, 20));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).getUserId()).isEqualTo(USER_ID);
    }

    @Test
    void getMerchantReviewsUsesAuthenticatedOwnersMerchantAndReplyFilter() {
        ProductReview review = makeReview();
        Merchant merchant = Merchant.register(MERCHANT_ID, OWNER_ID, "Acme", new BigDecimal("0.05"), clock);
        when(merchantPersistencePort.findByOwnerId(OWNER_ID)).thenReturn(Optional.of(merchant));
        when(productReviewPersistencePort.findByMerchantId(MERCHANT_ID, false, null, OffsetPagination.of(1, 10)))
                .thenReturn(List.of(review));
        when(productReviewPersistencePort.countByMerchantId(MERCHANT_ID, false, null)).thenReturn(11L);

        PageResult<ProductReview> page = reviewService.getMerchantReviews(
                OWNER_ID, false, null, OffsetPagination.of(1, 10));

        assertThat(page.content()).containsExactly(review);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(11L);
    }

    @Test
    void getMerchantReviewsRejectsOwnerWithoutMerchant() {
        when(merchantPersistencePort.findByOwnerId(OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.getMerchantReviews(
                OWNER_ID, null, null, OffsetPagination.of(0, 20)))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.MERCHANT_NOT_FOUND.getCode());
    }

    @Test
    void getAdminProductReviewsReturnsEveryStatus() {
        ProductReview review = makeReview();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(productReviewPersistencePort.findByProductId(PRODUCT_ID, OffsetPagination.of(0, 20)))
                .thenReturn(List.of(review));
        when(productReviewPersistencePort.countByProductId(PRODUCT_ID)).thenReturn(1L);

        PageResult<ProductReview> page = reviewService.getAdminProductReviews(
                PRODUCT_ID, OffsetPagination.of(0, 20));

        assertThat(page.content()).containsExactly(review);
        assertThat(page.totalElements()).isEqualTo(1L);
    }

    @Test
    void getAdminProductReviewsRejectsUnknownProduct() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.getAdminProductReviews(
                PRODUCT_ID, OffsetPagination.of(0, 20)))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_NOT_FOUND.getCode());
    }

    @Test
    void getReportedReturnsPage() {
        ProductReview review = makeReview();
        review.report(MERCHANT_ID, "abuse", FIXED);
        review.pullEvents();
        when(productReviewPersistencePort.findByStatus(ReviewStatus.REPORTED, OffsetPagination.of(0, 20)))
                .thenReturn(List.of(review));
        when(productReviewPersistencePort.countByStatus(ReviewStatus.REPORTED)).thenReturn(1L);

        PageResult<ProductReview> page = reviewService.getReportedReviews(OffsetPagination.of(0, 20));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).getStatus()).isEqualTo(ReviewStatus.REPORTED);
    }

    @Test
    void ratingSummaryReturnsAggregates() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(productReviewPersistencePort.getAverageRating(PRODUCT_ID)).thenReturn(4.5);
        when(productReviewPersistencePort.countByProductIdAndStatus(PRODUCT_ID, ReviewStatus.VISIBLE)).thenReturn(2L);
        when(productReviewPersistencePort.getRatingDistribution(PRODUCT_ID))
                .thenReturn(Map.of(5, 1L, 4, 1L, 3, 0L, 2, 0L, 1, 0L));

        RatingSummary summary = reviewService.getProductRatingSummary(PRODUCT_ID);

        assertThat(summary.average()).isEqualTo(4.5);
        assertThat(summary.total()).isEqualTo(2L);
        assertThat(summary.distribution()).containsEntry(5, 1L);
    }

    @Test
    void checkEligibilityRejectsPartialPurchaseSelector() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));

        assertThatThrownBy(() -> reviewService.checkEligibility(USER_ID, PRODUCT_ID, ORDER_ID, null))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());

        assertThatThrownBy(() -> reviewService.checkEligibility(USER_ID, PRODUCT_ID, null, "sku-1"))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void checkEligibilityReturnsAlreadyReviewed() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findLatestReviewablePurchase(USER_ID, List.of("sku-1")))
                .thenReturn(Optional.of(reviewablePurchase()));
        when(productReviewPersistencePort.existsByUserIdAndOrderIdAndSkuId(
                USER_ID, ORDER_ID, "sku-1")).thenReturn(true);

        ReviewEligibilityResult r = reviewService.checkEligibility(
                USER_ID, PRODUCT_ID, null, null);

        assertThat(r.canReview()).isFalse();
        assertThat(r.reason()).isEqualTo("ALREADY_REVIEWED");
        assertThat(r.orderId()).isEqualTo(ORDER_ID);
        assertThat(r.skuId()).isEqualTo("sku-1");
    }

    @Test
    void checkEligibilityReturnsNotPurchased() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findLatestReviewablePurchase(USER_ID, List.of("sku-1")))
                .thenReturn(Optional.empty());

        ReviewEligibilityResult r = reviewService.checkEligibility(
                USER_ID, PRODUCT_ID, null, null);

        assertThat(r.canReview()).isFalse();
        assertThat(r.reason()).isEqualTo("NOT_PURCHASED");
    }

    @Test
    void checkEligibilityReturnsTrueWhenPurchased() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(productWithSku("sku-1")));
        when(orderQueryPort.findLatestReviewablePurchase(USER_ID, List.of("sku-1")))
                .thenReturn(Optional.of(reviewablePurchase()));
        when(productReviewPersistencePort.existsByUserIdAndOrderIdAndSkuId(
                USER_ID, ORDER_ID, "sku-1")).thenReturn(false);

        ReviewEligibilityResult r = reviewService.checkEligibility(
                USER_ID, PRODUCT_ID, null, null);

        assertThat(r.canReview()).isTrue();
        assertThat(r.reason()).isNull();
        assertThat(r.orderId()).isEqualTo(ORDER_ID);
        assertThat(r.skuId()).isEqualTo("sku-1");
    }

    @Test
    void reviewNotFoundThrowsCorrectError() {
        when(productReviewPersistencePort.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.hide(new HideReviewCommand(ADMIN_ID, "missing")))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.REVIEW_NOT_FOUND.getCode());
    }
}
