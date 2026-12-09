package com.aionn.catalog.adapter.rest.controller;

import com.aionn.catalog.adapter.rest.dto.product.request.AssignCategoriesRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.EmergencyTakedownRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.UpdateDescriptionRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.UpdateMediaRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.UpdateProductContentRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.aionn.catalog.adapter.rest.dto.product.request.AssignBrandRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.BulkPriceUpdateRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.ChangeVariantParcelRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.ChangeVariantPriceRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.CreateProductRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.DeactivateProductRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.DefineAttributesRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.DefineVariantRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.RejectProductRequest;
import com.aionn.catalog.adapter.rest.dto.product.request.SearchCatalogRequest;
import com.aionn.catalog.adapter.rest.dto.product.response.BulkPriceUpdateResponse;
import com.aionn.catalog.adapter.rest.dto.product.response.ProductAnalyticsResponse;
import com.aionn.catalog.adapter.rest.dto.product.response.ProductResponse;
import com.aionn.catalog.adapter.rest.dto.product.response.MerchantProductStatsResponse;
import com.aionn.catalog.application.port.in.product.GetMerchantProductStatsQueryPort;
import com.aionn.catalog.adapter.rest.dto.product.response.ProductSearchResponse;
import com.aionn.catalog.adapter.rest.mapper.product.ProductDtoMapper;
import com.aionn.catalog.adapter.rest.mapper.product.ProductSearchCriteriaAssembler;
import com.aionn.catalog.adapter.rest.support.session.CurrentAdminId;
import com.aionn.catalog.adapter.rest.support.session.CurrentMerchantId;
import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.product.result.BulkPriceUpdateResult;
import com.aionn.catalog.application.dto.product.result.ProductResult;
import com.aionn.catalog.application.port.in.product.AssignBrandInputPort;
import com.aionn.catalog.application.port.in.product.AssignCategoriesInputPort;
import com.aionn.catalog.application.port.in.product.BulkPriceUpdateInputPort;
import com.aionn.catalog.application.port.in.product.ChangeVariantParcelInputPort;
import com.aionn.catalog.application.port.in.product.ChangeVariantPriceInputPort;
import com.aionn.catalog.application.port.in.product.CloneProductInputPort;
import com.aionn.catalog.application.port.in.product.CreateProductInputPort;
import com.aionn.catalog.application.port.in.product.DeactivateProductInputPort;
import com.aionn.catalog.application.port.in.product.DefineAttributesInputPort;
import com.aionn.catalog.application.port.in.product.DefineVariantInputPort;
import com.aionn.catalog.application.port.in.product.EmergencyTakedownInputPort;
import com.aionn.catalog.application.dto.analytics.result.ProductAnalyticsResult;
import com.aionn.catalog.application.dto.search.ProductSearchResult;
import com.aionn.catalog.application.port.in.product.GetProductAnalyticsInputPort;
import com.aionn.catalog.application.port.in.product.SearchProductCatalogInputPort;
import com.aionn.catalog.application.port.in.product.GetPersonalizedProductsInputPort;
import com.aionn.catalog.application.port.in.product.GetPopularProductsInputPort;
import com.aionn.catalog.application.port.in.product.GetProductInputPort;
import com.aionn.catalog.application.port.in.product.GetProductsBySkuIdsInputPort;
import com.aionn.catalog.application.port.in.product.GetRelatedProductsInputPort;
import com.aionn.catalog.application.port.in.product.TrackProductViewInputPort;
import com.aionn.catalog.adapter.rest.support.session.CurrentOwnerId;
import com.aionn.catalog.adapter.rest.support.session.OptionalOwnerId;
import com.aionn.catalog.application.port.in.product.ListProductsByMerchantInputPort;
import com.aionn.catalog.application.port.in.product.ListProductsByStatusInputPort;
import com.aionn.catalog.application.port.in.product.PublishProductInputPort;
import com.aionn.catalog.application.port.in.product.AdminPublishProductInputPort;
import com.aionn.catalog.application.port.in.product.RejectProductInputPort;
import com.aionn.catalog.application.port.in.product.RemoveVariantInputPort;
import com.aionn.catalog.application.port.in.product.DeleteProductInputPort;
import com.aionn.catalog.application.port.in.product.RestoreProductInputPort;
import com.aionn.catalog.application.port.in.product.UndeleteProductInputPort;
import com.aionn.catalog.application.port.in.product.SubmitForReviewInputPort;
import com.aionn.catalog.application.port.in.product.WithdrawReviewInputPort;
import com.aionn.catalog.application.port.in.product.SearchProductsInputPort;
import com.aionn.catalog.application.port.in.product.UpdateDescriptionInputPort;
import com.aionn.catalog.application.port.in.product.UpdateMediaInputPort;
import com.aionn.catalog.application.port.in.product.UpdateProductContentInputPort;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/catalog/products")
@RequiredArgsConstructor
@Tag(name = "Catalog - Product", description = "Product lifecycle, variants, pricing")
public class ProductController {

        private static final String PRODUCTS_FETCHED = "Products fetched";

        private final CreateProductInputPort createProductInputPort;
        private final CloneProductInputPort cloneProductInputPort;
        private final DefineVariantInputPort defineVariantInputPort;
        private final ChangeVariantPriceInputPort changeVariantPriceInputPort;
        private final ChangeVariantParcelInputPort changeVariantParcelInputPort;
        private final BulkPriceUpdateInputPort bulkPriceUpdateInputPort;
        private final AssignBrandInputPort assignBrandInputPort;
        private final AssignCategoriesInputPort assignCategoriesInputPort;
        private final DefineAttributesInputPort defineAttributesInputPort;
        private final PublishProductInputPort publishProductInputPort;
        private final AdminPublishProductInputPort adminPublishProductInputPort;
        private final SubmitForReviewInputPort submitForReviewInputPort;
        private final GetMerchantProductStatsQueryPort getMerchantProductStatsQueryPort;
        private final WithdrawReviewInputPort withdrawReviewInputPort;
        private final RejectProductInputPort rejectProductInputPort;
        private final DeactivateProductInputPort deactivateProductInputPort;
        private final RestoreProductInputPort restoreProductInputPort;
        private final DeleteProductInputPort deleteProductInputPort;
        private final UndeleteProductInputPort undeleteProductInputPort;
        private final GetProductInputPort getProductInputPort;
        private final GetProductsBySkuIdsInputPort getProductsBySkuIdsInputPort;
        private final ListProductsByMerchantInputPort listProductsByMerchantInputPort;
        private final ListProductsByStatusInputPort listProductsByStatusInputPort;
        private final RemoveVariantInputPort removeVariantInputPort;
        private final UpdateMediaInputPort updateMediaInputPort;
        private final UpdateDescriptionInputPort updateDescriptionInputPort;
        private final UpdateProductContentInputPort updateProductContentInputPort;
        private final EmergencyTakedownInputPort emergencyTakedownInputPort;
        private final SearchProductsInputPort searchProductsInputPort;
        private final GetRelatedProductsInputPort getRelatedProductsInputPort;
        private final GetPopularProductsInputPort getPopularProductsInputPort;
        private final GetPersonalizedProductsInputPort getPersonalizedProductsInputPort;
        private final TrackProductViewInputPort trackProductViewInputPort;
        private final GetProductAnalyticsInputPort getProductAnalyticsInputPort;
        private final SearchProductCatalogInputPort searchProductCatalogInputPort;
        private final ProductSearchCriteriaAssembler productSearchCriteriaAssembler;
        private final ProductDtoMapper productDtoMapper;

        @PostMapping
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Create product")
        public ResponseEntity<ApiResponse<ProductResponse>> create(
                        @CurrentMerchantId String merchantId,
                        @Valid @RequestBody CreateProductRequest request) {
                ProductResult result = createProductInputPort.execute(
                                productDtoMapper.toCreateProductCommand(merchantId, request));
                return ApiResponse.createdResponse("Product created", productDtoMapper.toResponse(result));
        }

        @PostMapping("/{productId}/clone")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Clone product")
        public ResponseEntity<ApiResponse<ProductResponse>> clone(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = cloneProductInputPort.execute(
                                productDtoMapper.toCloneProductCommand(productId, merchantId));
                return ApiResponse.createdResponse("Product cloned", productDtoMapper.toResponse(result));
        }

        @PostMapping("/{productId}/variants")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Define variant (SKU)")
        public ResponseEntity<ApiResponse<ProductResponse>> defineVariant(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody DefineVariantRequest request) {
                ProductResult result = defineVariantInputPort.execute(
                                productDtoMapper.toDefineVariantCommand(productId, merchantId, request));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Variant defined"));
        }

        @PutMapping("/{productId}/variants/{skuId}/price")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Change variant price")
        public ResponseEntity<ApiResponse<ProductResponse>> changeVariantPrice(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @PathVariable String skuId,
                        @Valid @RequestBody ChangeVariantPriceRequest request) {
                ProductResult result = changeVariantPriceInputPort.execute(
                                productDtoMapper.toChangeVariantPriceCommand(productId, merchantId, skuId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result), "Variant price updated"));
        }

        @PutMapping("/{productId}/variants/{skuId}/parcel")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Update variant shipping parcel characteristics")
        public ResponseEntity<ApiResponse<ProductResponse>> changeVariantParcel(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @PathVariable String skuId,
                        @Valid @RequestBody ChangeVariantParcelRequest request) {
                ProductResult result = changeVariantParcelInputPort.execute(
                                productDtoMapper.toChangeVariantParcelCommand(productId, merchantId, skuId, request));
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponse(result), "Variant parcel updated"));
        }

        @PutMapping("/variants/prices")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Bulk update prices")
        public ResponseEntity<ApiResponse<BulkPriceUpdateResponse>> bulkUpdatePrices(
                        @CurrentMerchantId String merchantId,
                        @Valid @RequestBody BulkPriceUpdateRequest request) {
                BulkPriceUpdateResult result = bulkPriceUpdateInputPort.execute(
                                productDtoMapper.toBulkPriceUpdateCommand(merchantId, request));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toBulkUpdateResponse(result),
                                "Bulk prices updated"));
        }

        @PutMapping("/{productId}/brand")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Assign brand")
        public ResponseEntity<ApiResponse<ProductResponse>> assignBrand(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody AssignBrandRequest request) {
                ProductResult result = assignBrandInputPort.execute(
                                productDtoMapper.toAssignBrandCommand(productId, merchantId, request));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Brand assigned"));
        }

        @PutMapping("/{productId}/categories")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Assign categories")
        public ResponseEntity<ApiResponse<ProductResponse>> assignCategories(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody AssignCategoriesRequest request) {
                ProductResult result = assignCategoriesInputPort.execute(
                                productDtoMapper.toAssignCategoriesCommand(productId, merchantId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result), "Categories assigned"));
        }

        @PutMapping("/{productId}/attributes")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Define attributes")
        public ResponseEntity<ApiResponse<ProductResponse>> defineAttributes(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody DefineAttributesRequest request) {
                ProductResult result = defineAttributesInputPort.execute(
                                productDtoMapper.toDefineAttributesCommand(productId, merchantId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result), "Attributes defined"));
        }

        @PostMapping("/{productId}/publish")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Publish product")
        public ResponseEntity<ApiResponse<ProductResponse>> publish(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = publishProductInputPort
                                .execute(productDtoMapper.toPublishProductCommand(productId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Product published"));
        }

        @PostMapping("/admin/{productId}/approve")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Approve a product awaiting moderation")
        public ResponseEntity<ApiResponse<ProductResponse>> adminApprove(
                        @CurrentAdminId String adminId,
                        @PathVariable String productId) {
                ProductResult result = adminPublishProductInputPort.execute(productId, adminId);
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponse(result), "Product approved"));
        }

        @PostMapping("/{productId}/submit-review")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Submit product for review")
        public ResponseEntity<ApiResponse<ProductResponse>> submitForReview(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = submitForReviewInputPort
                                .execute(productDtoMapper.toSubmitForReviewCommand(productId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result),
                                "Product submitted for review"));
        }

        @PostMapping("/{productId}/withdraw-review")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Withdraw product review submission")
        public ResponseEntity<ApiResponse<ProductResponse>> withdrawReview(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = withdrawReviewInputPort
                                .execute(productDtoMapper.toWithdrawReviewCommand(productId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result),
                                "Product review withdrawn"));
        }

        @PostMapping("/{productId}/reject")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Reject product creation/update")
        public ResponseEntity<ApiResponse<ProductResponse>> reject(
                        @CurrentAdminId String adminId,
                        @PathVariable String productId,
                        @Valid @RequestBody RejectProductRequest request) {
                ProductResult result = rejectProductInputPort.execute(
                                productDtoMapper.toRejectProductCommand(productId, adminId, request));
                return ResponseEntity.ok(
                                ApiResponse.success(productDtoMapper.toResponse(result), "Product review rejected"));
        }

        @PostMapping("/{productId}/deactivate")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Deactivate product")
        public ResponseEntity<ApiResponse<ProductResponse>> deactivate(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody DeactivateProductRequest request) {
                ProductResult result = deactivateProductInputPort.execute(
                                productDtoMapper.toDeactivateProductCommand(productId, merchantId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result), "Product deactivated"));
        }

        @PostMapping("/{productId}/restore")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Restore archived/deleted product")
        public ResponseEntity<ApiResponse<ProductResponse>> restore(
                        @CurrentAdminId String adminId,
                        @PathVariable String productId) {
                ProductResult result = restoreProductInputPort.execute(
                                productDtoMapper.toRestoreProductCommand(productId, adminId));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Product restored"));
        }

        @PostMapping("/{productId}/delete")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Soft-delete a product")
        public ResponseEntity<ApiResponse<ProductResponse>> delete(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = deleteProductInputPort.execute(
                                new com.aionn.catalog.application.dto.product.command.DeleteProductCommand(
                                                productId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponse(result), "Product deleted"));
        }

        @PostMapping("/{productId}/undelete")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Restore a soft-deleted product")
        public ResponseEntity<ApiResponse<ProductResponse>> undelete(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId) {
                ProductResult result = undeleteProductInputPort.execute(
                                new com.aionn.catalog.application.dto.product.command.UndeleteProductCommand(
                                                productId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponse(result), "Product restored"));
        }

        @GetMapping("/{productId}")
        @Operation(summary = "Get product")
        public ResponseEntity<ApiResponse<ProductResponse>> get(@PathVariable String productId) {
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponse(
                                                getProductInputPort.execute(productDtoMapper.toGetQuery(productId))),
                                "Product fetched"));
        }

        @GetMapping("/merchant")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "List merchant products")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> listMyProducts(
                        @CurrentMerchantId String merchantId,
                        @RequestParam(required = false) String search,
                        @RequestParam(required = false) ProductStatus status,
                        @RequestParam(required = false) List<String> categoryIds,
                        @RequestParam(required = false) BigDecimal minPrice,
                        @RequestParam(required = false) BigDecimal maxPrice,
                        @RequestParam(required = false) String sort,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                PageResult<ProductResult> results = listProductsByMerchantInputPort.execute(
                                productDtoMapper.toListByMerchantQuery(
                                                merchantId, page, size, search, status,
                                                categoryIds, minPrice, maxPrice, sort));
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                productDtoMapper.toResponses(results.content()),
                                PageMetadata.of(results.page(), results.size(), results.totalElements()),
                                PRODUCTS_FETCHED));
        }

        @GetMapping("/merchant/stats")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Merchant product counters")
        public ResponseEntity<ApiResponse<MerchantProductStatsResponse>> merchantStats(
                        @CurrentMerchantId String merchantId) {
                MerchantProductStatsResponse response = productDtoMapper.toMerchantProductStatsResponse(
                                getMerchantProductStatsQueryPort.execute(merchantId));
                return ResponseEntity.ok(ApiResponse.success(response, "Product stats fetched"));
        }

        @GetMapping("/admin/reviews")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "List products by moderation status")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> listPendingReviews(
                        @RequestParam(required = false) ProductStatus status,
                        @RequestParam(required = false) String search,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                ProductStatus targetStatus = status == null ? ProductStatus.PENDING_REVIEW : status;
                PageResult<ProductResult> results = listProductsByStatusInputPort.execute(
                                productDtoMapper.toListByStatusQuery(
                                                targetStatus, search, page, size));
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                productDtoMapper.toResponses(results.content()),
                                PageMetadata.of(results.page(), results.size(), results.totalElements()),
                                PRODUCTS_FETCHED));
        }

        @PostMapping("/{productId}/variants/{skuId}/remove")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Remove variant")
        public ResponseEntity<ApiResponse<ProductResponse>> removeVariant(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @PathVariable String skuId) {
                ProductResult result = removeVariantInputPort.execute(
                                productDtoMapper.toRemoveVariantCommand(productId, skuId, merchantId));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Variant removed"));
        }

        @PutMapping("/{productId}/media")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Update product media")
        public ResponseEntity<ApiResponse<ProductResponse>> updateMedia(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody UpdateMediaRequest request) {
                ProductResult result = updateMediaInputPort.execute(
                                productDtoMapper.toUpdateMediaCommand(productId, merchantId, request));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result), "Media updated"));
        }

        @PutMapping("/{productId}/content")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Update product content in one request")
        public ResponseEntity<ApiResponse<ProductResponse>> updateContent(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody UpdateProductContentRequest request) {
                ProductResult result = updateProductContentInputPort.execute(
                                productDtoMapper.toUpdateProductContentCommand(productId, merchantId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result),
                                                "Product content updated"));
        }

        @PutMapping("/{productId}/description")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Update product description")
        public ResponseEntity<ApiResponse<ProductResponse>> updateDescription(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String productId,
                        @Valid @RequestBody UpdateDescriptionRequest request) {
                ProductResult result = updateDescriptionInputPort.execute(
                                productDtoMapper.toUpdateDescriptionCommand(productId, merchantId, request));
                return ResponseEntity
                                .ok(ApiResponse.success(productDtoMapper.toResponse(result), "Description updated"));
        }

        @PostMapping("/{productId}/takedown")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Emergency product takedown")
        public ResponseEntity<ApiResponse<ProductResponse>> emergencyTakedown(
                        @CurrentAdminId String adminId,
                        @PathVariable String productId,
                        @Valid @RequestBody EmergencyTakedownRequest request) {
                ProductResult result = emergencyTakedownInputPort.execute(
                                productDtoMapper.toEmergencyTakedownCommand(productId, adminId, request));
                return ResponseEntity.ok(ApiResponse.success(productDtoMapper.toResponse(result),
                                "Emergency takedown executed"));
        }

        @GetMapping("/search")
        @Operation(summary = "Search products")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> search(
                        @RequestParam(required = false, defaultValue = "") String keyword,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                PageResult<ProductResult> results = searchProductsInputPort.execute(
                                productDtoMapper.toSearchQuery(keyword, page, size));
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                productDtoMapper.toResponses(results.content()),
                                PageMetadata.of(results.page(), results.size(), results.totalElements()),
                                PRODUCTS_FETCHED));
        }

        @GetMapping("/by-skus")
        @Operation(summary = "Get products by SKU IDs")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> getBySkuIds(@RequestParam List<String> skuIds) {
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponses(getProductsBySkuIdsInputPort
                                                .execute(productDtoMapper.toBySkuIdsQuery(skuIds))),
                                PRODUCTS_FETCHED));
        }

        @GetMapping("/{productId}/recommendations")
        @Operation(summary = "Get related products", deprecated = true, description = "Deprecated - use GET /api/v1/recommendations/products/{productId}/similar, which ranks on observed co-interaction instead of shared category")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> getRelated(
                        @PathVariable String productId,
                        @RequestParam(defaultValue = "5") int limit) {
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponses(getRelatedProductsInputPort
                                                .execute(productDtoMapper.toRelatedQuery(productId, limit))),
                                PRODUCTS_FETCHED));
        }

        @GetMapping("/recommendations/popular")
        @Operation(summary = "Get popular products", deprecated = true, description = "Deprecated - use GET /api/v1/recommendations/home, which an anonymous caller receives as trending; this variant sorts on rating rather than on what is selling")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> getPopular(
                        @RequestParam(defaultValue = "5") int limit) {
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponses(getPopularProductsInputPort
                                                .execute(productDtoMapper.toPopularQuery(limit))),
                                PRODUCTS_FETCHED));
        }

        @GetMapping("/recommendations/personalized")
        @Operation(summary = "Get personalized products", deprecated = true, description = "Deprecated - use GET /api/v1/recommendations/home, which serves authenticated callers personalized recommendations based on their own behaviour, and serves unauthenticated callers anonymous/trending recommendations.")
        public ResponseEntity<ApiResponse<List<ProductResponse>>> getPersonalized(
                        @OptionalOwnerId String userId,
                        @RequestParam(required = false) List<String> categoryIds,
                        @RequestParam(required = false) List<String> brandIds,
                        @RequestParam(defaultValue = "5") int limit) {
                return ResponseEntity.ok(ApiResponse.success(
                                productDtoMapper.toResponses(getPersonalizedProductsInputPort
                                                .execute(productDtoMapper.toPersonalizedQuery(
                                                                userId, categoryIds, brandIds, limit))),
                                PRODUCTS_FETCHED));
        }

        @PostMapping("/{productId}/view")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Track product view")
        public ResponseEntity<ApiResponse<Void>> trackView(
                        @CurrentOwnerId String ownerId,
                        @PathVariable String productId) {
                trackProductViewInputPort.execute(productDtoMapper.toTrackProductViewCommand(productId, ownerId));
                return ResponseEntity.ok(ApiResponse.success(null, "Product view tracked"));
        }

        @GetMapping("/admin/analytics")
        @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Get merchant product analytics")
        public ResponseEntity<ApiResponse<ProductAnalyticsResponse>> getMerchantAnalytics() {
                ProductAnalyticsResult result = getProductAnalyticsInputPort.execute();
                return ResponseEntity.ok(
                                ApiResponse.success(productDtoMapper.toAnalyticsResponse(result), "Analytics fetched"));
        }

        @GetMapping("/search/catalog")
        @Operation(summary = "Search product catalog with facets")
        public ResponseEntity<ApiResponse<ProductSearchResponse>> searchProductCatalog(
                        @OptionalOwnerId String userId,
                        @RequestParam(required = false) String q,
                        @RequestParam(required = false) String merchantId,
                        @RequestParam(required = false) List<String> categoryIds,
                        @RequestParam(required = false) List<String> brandIds,
                        @RequestParam(required = false) BigDecimal priceMin,
                        @RequestParam(required = false) BigDecimal priceMax,
                        @RequestParam(required = false) Double ratingMin,
                        @RequestParam(required = false) Boolean onSale,
                        @RequestParam(required = false) List<String> collectionIds,
                        @RequestParam(required = false) List<String> provinceCodes,
                        @RequestParam(required = false, defaultValue = "RELEVANCE") String sort,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                        @RequestParam(required = false) Map<String, String> allParams) {
                ProductSearchResult result = searchProductCatalogInputPort.execute(
                                productSearchCriteriaAssembler.toCriteria(new SearchCatalogRequest(
                                                q, merchantId, categoryIds, brandIds, priceMin, priceMax,
                                                ratingMin, onSale, collectionIds, provinceCodes, sort, page,
                                                size, allParams)),
                                userId);
                return ResponseEntity.ok(
                                ApiResponse.success(productDtoMapper.toSearchResponse(result), PRODUCTS_FETCHED));
        }
}
