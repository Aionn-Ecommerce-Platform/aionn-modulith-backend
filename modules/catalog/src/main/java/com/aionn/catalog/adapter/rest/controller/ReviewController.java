package com.aionn.catalog.adapter.rest.controller;

import com.aionn.catalog.adapter.rest.dto.review.request.MerchantReplyRequest;
import com.aionn.catalog.adapter.rest.dto.review.request.ReportReviewRequest;
import com.aionn.catalog.adapter.rest.dto.review.request.SubmitReviewRequest;
import com.aionn.catalog.adapter.rest.dto.review.request.UpdateReviewRequest;
import com.aionn.catalog.adapter.rest.dto.review.response.ReviewResponse;
import com.aionn.catalog.adapter.rest.mapper.review.ReviewDtoMapper;
import com.aionn.catalog.adapter.rest.support.session.CurrentAdminId;
import com.aionn.catalog.adapter.rest.support.session.CurrentOwnerId;
import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.review.result.RatingSummary;
import com.aionn.catalog.application.dto.review.result.ReviewEligibilityResult;
import com.aionn.catalog.adapter.rest.dto.review.response.ReviewEligibilityResponse;
import com.aionn.catalog.application.dto.review.result.ReviewResult;
import com.aionn.catalog.application.port.in.review.AdminDeleteReviewInputPort;
import com.aionn.catalog.application.port.in.review.CheckReviewEligibilityInputPort;
import com.aionn.catalog.application.port.in.review.DeleteReviewInputPort;
import com.aionn.catalog.application.port.in.review.GetMyReviewsInputPort;
import com.aionn.catalog.application.port.in.review.GetMerchantReviewsInputPort;
import com.aionn.catalog.application.port.in.review.GetAdminProductReviewsInputPort;
import com.aionn.catalog.application.port.in.review.GetAdminReviewsInputPort;
import com.aionn.catalog.application.port.in.review.GetProductRatingSummaryInputPort;
import com.aionn.catalog.application.port.in.review.GetReportedReviewsInputPort;
import com.aionn.catalog.application.port.in.review.GetReviewsByProductInputPort;
import com.aionn.catalog.application.port.in.review.HideReviewInputPort;
import com.aionn.catalog.application.port.in.review.MerchantReplyReviewInputPort;
import com.aionn.catalog.application.port.in.review.ReportReviewInputPort;
import com.aionn.catalog.application.port.in.review.RestoreReviewInputPort;
import com.aionn.catalog.application.port.in.review.SubmitReviewInputPort;
import com.aionn.catalog.application.port.in.review.UpdateReviewInputPort;
import com.aionn.catalog.domain.valueobject.ReviewStatus;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

import java.util.List;

@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
@Tag(name = "Catalog - Review", description = "Product review submit, update, reply, report, moderation")
public class ReviewController {

        private final SubmitReviewInputPort submitReviewInputPort;
        private final UpdateReviewInputPort updateReviewInputPort;
        private final DeleteReviewInputPort deleteReviewInputPort;
        private final MerchantReplyReviewInputPort merchantReplyReviewInputPort;
        private final ReportReviewInputPort reportReviewInputPort;
        private final HideReviewInputPort hideReviewInputPort;
        private final AdminDeleteReviewInputPort adminDeleteReviewInputPort;
        private final RestoreReviewInputPort restoreReviewInputPort;
        private final GetReviewsByProductInputPort getReviewsByProductInputPort;
        private final GetMyReviewsInputPort getMyReviewsInputPort;
        private final GetMerchantReviewsInputPort getMerchantReviewsInputPort;
        private final GetAdminProductReviewsInputPort getAdminProductReviewsInputPort;
        private final GetAdminReviewsInputPort getAdminReviewsInputPort;
        private final GetReportedReviewsInputPort getReportedReviewsInputPort;
        private final GetProductRatingSummaryInputPort getProductRatingSummaryInputPort;
        private final CheckReviewEligibilityInputPort checkReviewEligibilityInputPort;
        private final ReviewDtoMapper reviewDtoMapper;

        @PostMapping("/products/{productId}/reviews")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Submit review")
        public ResponseEntity<ApiResponse<ReviewResponse>> submit(
                        @CurrentOwnerId String userId,
                        @PathVariable String productId,
                        @Valid @RequestBody SubmitReviewRequest request) {
                ReviewResult result = submitReviewInputPort.execute(
                                reviewDtoMapper.toSubmitReviewCommand(userId, productId, request));
                return ApiResponse.createdResponse("Review submitted", reviewDtoMapper.toResponse(result));
        }

        @PutMapping("/reviews/{reviewId}")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Update own review")
        public ResponseEntity<ApiResponse<ReviewResponse>> update(
                        @CurrentOwnerId String userId,
                        @PathVariable String reviewId,
                        @Valid @RequestBody UpdateReviewRequest request) {
                ReviewResult result = updateReviewInputPort.execute(
                                reviewDtoMapper.toUpdateReviewCommand(userId, reviewId, request));
                return ResponseEntity.ok(ApiResponse.success(reviewDtoMapper.toResponse(result), "Review updated"));
        }

        @DeleteMapping("/reviews/{reviewId}")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Delete own review")
        public ResponseEntity<Void> delete(
                        @CurrentOwnerId String userId,
                        @PathVariable String reviewId) {
                deleteReviewInputPort.execute(reviewDtoMapper.toDeleteCommand(userId, reviewId));
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/reviews/{reviewId}/reply")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Merchant replies to review")
        public ResponseEntity<ApiResponse<ReviewResponse>> reply(
                        @CurrentOwnerId String ownerId,
                        @PathVariable String reviewId,
                        @Valid @RequestBody MerchantReplyRequest request) {
                ReviewResult result = merchantReplyReviewInputPort.execute(
                                reviewDtoMapper.toMerchantReplyCommand(ownerId, reviewId, request));
                return ResponseEntity.ok(ApiResponse.success(reviewDtoMapper.toResponse(result), "Reply saved"));
        }

        @PostMapping("/reviews/{reviewId}/report")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Merchant reports abusive review")
        public ResponseEntity<ApiResponse<ReviewResponse>> report(
                        @CurrentOwnerId String ownerId,
                        @PathVariable String reviewId,
                        @Valid @RequestBody ReportReviewRequest request) {
                ReviewResult result = reportReviewInputPort.execute(
                                reviewDtoMapper.toReportReviewCommand(ownerId, reviewId, request));
                return ResponseEntity.ok(ApiResponse.success(reviewDtoMapper.toResponse(result), "Review reported"));
        }

        @PostMapping("/admin/reviews/{reviewId}/hide")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Admin hides a review")
        public ResponseEntity<ApiResponse<ReviewResponse>> adminHide(
                        @CurrentAdminId String adminId,
                        @PathVariable String reviewId) {
                ReviewResult result = hideReviewInputPort.execute(reviewDtoMapper.toHideCommand(adminId, reviewId));
                return ResponseEntity.ok(ApiResponse.success(reviewDtoMapper.toResponse(result), "Review hidden"));
        }

        @DeleteMapping("/admin/reviews/{reviewId}")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Admin soft-deletes a review")
        public ResponseEntity<Void> adminDelete(
                        @CurrentAdminId String adminId,
                        @PathVariable String reviewId) {
                adminDeleteReviewInputPort.execute(reviewDtoMapper.toAdminDeleteCommand(adminId, reviewId));
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/admin/reviews/{reviewId}/restore")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Admin restores a reported or hidden review")
        public ResponseEntity<ApiResponse<ReviewResponse>> adminRestore(
                        @CurrentAdminId String adminId,
                        @PathVariable String reviewId) {
                ReviewResult result = restoreReviewInputPort
                                .execute(reviewDtoMapper.toRestoreCommand(adminId, reviewId));
                return ResponseEntity.ok(ApiResponse.success(reviewDtoMapper.toResponse(result), "Review restored"));
        }

        @GetMapping("/products/{productId}/reviews")
        @Operation(summary = "List visible reviews of a product")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> listByProduct(
                        @PathVariable String productId,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
                PageResult<ReviewResult> result = getReviewsByProductInputPort.execute(
                                reviewDtoMapper.toReviewsByProductQuery(productId, page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "Reviews fetched"));
        }

        @GetMapping("/products/{productId}/rating-summary")
        @Operation(summary = "Rating summary for a product")
        public ResponseEntity<ApiResponse<RatingSummary>> ratingSummary(@PathVariable String productId) {
                return ResponseEntity.ok(ApiResponse.success(
                                getProductRatingSummaryInputPort.execute(reviewDtoMapper.toRatingSummaryQuery(productId)),
                                "Rating summary fetched"));
        }

        @GetMapping("/reviews/mine")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "List my reviews")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> myReviews(
                        @CurrentOwnerId String userId,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
                PageResult<ReviewResult> result = getMyReviewsInputPort.execute(
                                reviewDtoMapper.toMyReviewsQuery(userId, page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "My reviews fetched"));
        }

        @GetMapping("/merchant/reviews")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "List reviews for products owned by the authenticated merchant")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> merchantReviews(
                        @CurrentOwnerId String ownerId,
                        @RequestParam(required = false) Boolean replied,
                        @RequestParam(required = false) String search,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                PageResult<ReviewResult> result = getMerchantReviewsInputPort.execute(
                                reviewDtoMapper.toMerchantReviewsQuery(ownerId, replied, search, page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "Merchant reviews fetched"));
        }

        @GetMapping("/admin/reviews")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "List all reviews for moderation")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> adminReviews(
                        @RequestParam(required = false) String search,
                        @RequestParam(required = false) ReviewStatus status,
                        @RequestParam(required = false) @Min(1) @Max(5) Integer rating,
                        @RequestParam(required = false)
                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false)
                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                java.time.Instant fromInstant = from == null ? null
                                : from.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
                java.time.Instant toInstant = to == null ? null
                                : to.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
                PageResult<ReviewResult> result = getAdminReviewsInputPort.execute(
                                reviewDtoMapper.toAdminReviewsQuery(search, status, rating,
                                                fromInstant, toInstant, page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "Reviews fetched for moderation"));
        }

        @GetMapping("/admin/reviews/reported")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "List reported reviews")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> listReported(
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
                PageResult<ReviewResult> result = getReportedReviewsInputPort.execute(
                                reviewDtoMapper.toReportedReviewsQuery(page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "Reported reviews fetched"));
        }

        @GetMapping("/admin/products/{productId}/reviews")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "List all review statuses for a product")
        public ResponseEntity<ApiResponse<List<ReviewResponse>>> adminProductReviews(
                        @PathVariable String productId,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                PageResult<ReviewResult> result = getAdminProductReviewsInputPort.execute(
                                reviewDtoMapper.toAdminProductReviewsQuery(productId, page, size));
                List<ReviewResponse> responses = reviewDtoMapper.toResponses(result.content());
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(result.page(), result.size(), result.totalElements()),
                                "Product reviews fetched for moderation"));
        }

        @GetMapping("/products/{productId}/reviews/eligibility")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Check if authenticated user can review this product")
        public ResponseEntity<ApiResponse<ReviewEligibilityResponse>> checkEligibility(
                        @CurrentOwnerId String userId,
                        @PathVariable String productId,
                        @RequestParam(required = false) String orderId,
                        @RequestParam(required = false) String skuId) {
                ReviewEligibilityResult result = checkReviewEligibilityInputPort
                                .execute(reviewDtoMapper.toEligibilityQuery(
                                                userId, productId, orderId, skuId));
                return ResponseEntity.ok(ApiResponse.success(
                                reviewDtoMapper.toResponse(result), "Eligibility checked"));
        }
}
