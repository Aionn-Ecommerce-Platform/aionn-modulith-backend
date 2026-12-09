package com.aionn.ordering.adapter.rest.controller;

import com.aionn.ordering.adapter.rest.dto.request.*;
import com.aionn.ordering.adapter.rest.support.session.CurrentAdminId;
import com.aionn.ordering.adapter.rest.dto.response.OrderGroupResponse;
import com.aionn.ordering.adapter.rest.dto.response.OrderResponse;
import com.aionn.ordering.adapter.rest.dto.response.MerchantOrderAnalyticsResponse;
import com.aionn.ordering.adapter.rest.dto.response.PlatformOrderAnalyticsResponse;
import com.aionn.ordering.adapter.rest.dto.response.TopProductResponse;
import com.aionn.ordering.adapter.rest.mapper.OrderingDtoMapper;
import com.aionn.ordering.adapter.rest.support.session.CurrentMerchantId;
import com.aionn.ordering.adapter.rest.support.session.CurrentUserId;
import com.aionn.ordering.application.dto.order.result.MerchantOrderAnalyticsResult;
import com.aionn.ordering.application.dto.order.result.OrderPageResult;
import com.aionn.ordering.application.dto.order.result.PlatformOrderAnalyticsResult;
import com.aionn.ordering.application.dto.order.result.TopProductResult;
import com.aionn.ordering.application.port.in.order.*;
import com.aionn.ordering.application.port.in.order.GetMerchantOrderStatsQueryPort;
import com.aionn.platform.web.response.ApiResponse;
import com.aionn.platform.web.response.PageMetadata;
import com.aionn.platform.web.support.idempotency.IdempotentRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ordering/orders")
@RequiredArgsConstructor
@Tag(name = "Ordering - Order", description = "Order placement and lifecycle")
public class OrderController {

        private final PlaceOrderInputPort placeOrderInputPort;
        private final PlaceOrderGroupInputPort placeOrderGroupInputPort;
        private final ConfirmPreparationInputPort confirmPreparationInputPort;
        private final CancelOrderInputPort cancelOrderInputPort;
        private final AdminCancelOrderInputPort adminCancelOrderInputPort;
        private final RejectOrderInputPort rejectOrderInputPort;
        private final ChangeShippingInfoInputPort changeShippingInfoInputPort;
    private final ChangeShippingAddressInputPort changeShippingAddressInputPort;
        private final ConfirmShippedInputPort confirmShippedInputPort;
        private final ConfirmDeliveredInputPort confirmDeliveredInputPort;
        private final GetOrderInputPort getOrderInputPort;
        private final ListOrdersInputPort listOrdersInputPort;
        private final AdminListOrdersInputPort adminListOrdersInputPort;
        private final GetMerchantOrderStatsQueryPort getMerchantOrderStatsQueryPort;
        private final GetMerchantOrderAnalyticsInputPort getMerchantOrderAnalyticsInputPort;
        private final GetPlatformOrderAnalyticsInputPort getPlatformOrderAnalyticsInputPort;
        private final GetTopProductsInputPort getTopProductsInputPort;
        private final OrderingDtoMapper dtoMapper;

        @PostMapping
        @IdempotentRequest(ttlSeconds = 300)
        @PreAuthorize("hasAuthority('ROLE_BUYER')")
        @Operation(summary = "Place order")
        public ResponseEntity<ApiResponse<OrderResponse>> place(
                        @CurrentUserId String userId,
                        @RequestHeader("Idempotency-Key") String idempotencyKey,
                        @Valid @RequestBody PlaceOrderRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                placeOrderInputPort.execute(
                                                dtoMapper.toPlaceOrderCommand(userId, idempotencyKey, request)));
                return ApiResponse.createdResponse("Order placed", response);
        }

        @PostMapping("/group")
        @IdempotentRequest(ttlSeconds = 300)
        @PreAuthorize("hasAuthority('ROLE_BUYER')")
        @Operation(summary = "Place a multi-merchant order group (one payment for all shops)")
        public ResponseEntity<ApiResponse<OrderGroupResponse>> placeGroup(
                        @CurrentUserId String userId,
                        @RequestHeader("Idempotency-Key") String idempotencyKey,
                        @Valid @RequestBody PlaceOrderRequest request) {
                OrderGroupResponse response = dtoMapper.toResponse(
                                placeOrderGroupInputPort.execute(
                                                dtoMapper.toPlaceOrderCommand(userId, idempotencyKey, request)));
                return ApiResponse.createdResponse("Order group placed", response);
        }

        @PostMapping("/{orderId}/confirm-preparation")
        @PreAuthorize("hasAnyAuthority('ROLE_MERCHANT','ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Merchant confirms preparation")
        public ResponseEntity<ApiResponse<OrderResponse>> confirmPreparation(
                        @CurrentMerchantId String ownerId,
                        @PathVariable String orderId,
                        @Valid @RequestBody(required = false) ConfirmPreparationRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                confirmPreparationInputPort
                                                .execute(dtoMapper.toConfirmPreparationCommand(orderId, ownerId)));
                return ResponseEntity.ok(ApiResponse.success(response, "Preparation confirmed"));
        }

        @PostMapping("/{orderId}/cancel")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "User cancel")
        public ResponseEntity<ApiResponse<OrderResponse>> cancel(
                        @CurrentUserId String userId,
                        @PathVariable String orderId,
                        @Valid @RequestBody CancelOrderRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                cancelOrderInputPort.execute(dtoMapper.toCancelOrderCommand(orderId, userId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Order cancelled"));
        }

        @PostMapping("/admin/{orderId}/cancel")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "Admin override cancel")
        public ResponseEntity<ApiResponse<OrderResponse>> adminCancel(
                        @CurrentAdminId String adminId,
                        @PathVariable String orderId,
                        @Valid @RequestBody CancelOrderRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                adminCancelOrderInputPort.execute(
                                                dtoMapper.toAdminCancelOrderCommand(orderId, adminId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Order cancelled by admin"));
        }

        @PostMapping("/{orderId}/reject")
        @PreAuthorize("hasAnyAuthority('ROLE_MERCHANT','ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Merchant reject")
        public ResponseEntity<ApiResponse<OrderResponse>> reject(
                        @CurrentMerchantId String ownerId,
                        @PathVariable String orderId,
                        @Valid @RequestBody RejectOrderRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                rejectOrderInputPort
                                                .execute(dtoMapper.toRejectOrderCommand(orderId, ownerId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Order rejected"));
        }

        @PutMapping("/{orderId}/shipping-info")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Change shipping info")
        public ResponseEntity<ApiResponse<OrderResponse>> changeShippingInfo(
                        @CurrentUserId String userId,
                        @PathVariable String orderId,
                        @Valid @RequestBody ChangeShippingInfoRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                changeShippingInfoInputPort.execute(
                                                dtoMapper.toChangeShippingInfoCommand(orderId, userId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Shipping info changed"));
        }

        @PutMapping("/{orderId}/merchant/shipping-address")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Merchant updates the shipping address (keeps the shipping fee)")
        public ResponseEntity<ApiResponse<OrderResponse>> changeShippingAddress(
                        @CurrentMerchantId String merchantId,
                        @PathVariable String orderId,
                        @Valid @RequestBody ChangeShippingInfoRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                changeShippingAddressInputPort.execute(
                                                dtoMapper.toChangeShippingAddressCommand(
                                                                orderId, merchantId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Shipping address changed"));
        }

        @PostMapping("/{orderId}/ship")
        @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Mark shipped")
        public ResponseEntity<ApiResponse<OrderResponse>> ship(
                        @CurrentAdminId String adminId,
                        @PathVariable String orderId,
                        @Valid @RequestBody ConfirmShippedRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                confirmShippedInputPort.execute(
                                                dtoMapper.toAdminConfirmShippedCommand(orderId, adminId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Order shipped"));
        }

        @PostMapping("/{orderId}/complete")
        @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Complete order")
        public ResponseEntity<ApiResponse<OrderResponse>> complete(
                        @CurrentAdminId String adminId,
                        @PathVariable String orderId,
                        @Valid @RequestBody AdminOrderOverrideRequest request) {
                OrderResponse response = dtoMapper.toResponse(
                                confirmDeliveredInputPort.execute(
                                                dtoMapper.toAdminConfirmDeliveredCommand(orderId, adminId, request)));
                return ResponseEntity.ok(ApiResponse.success(response, "Order completed"));
        }

        @GetMapping("/merchant")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "List merchant orders")
        public ResponseEntity<ApiResponse<List<OrderResponse>>> listForMerchant(
                        @CurrentMerchantId String ownerId,
                        @RequestParam(required = false) String status,
                        @RequestParam(required = false) String search,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
                OrderPageResult result = listOrdersInputPort.executePaged(
                                ownerId, "MERCHANT", status, search, from, to, page, limit);
                List<OrderResponse> responses = result.content().stream()
                                .map(dtoMapper::toResponse)
                                .toList();
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(page, limit, result.totalElements()),
                                "Orders fetched"));
        }

        @GetMapping("/merchant/stats")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Merchant order counts by status")
        public ResponseEntity<ApiResponse<Map<String, Long>>> merchantOrderStats(
                        @CurrentMerchantId String ownerId) {
                return ResponseEntity.ok(ApiResponse.success(
                                getMerchantOrderStatsQueryPort.execute(ownerId),
                                "Order stats fetched"));
        }

        @GetMapping("/merchant/analytics")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Get merchant order analytics")
        public ResponseEntity<ApiResponse<MerchantOrderAnalyticsResponse>> merchantAnalytics(
                        @CurrentMerchantId String ownerId,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
                MerchantOrderAnalyticsResult result = getMerchantOrderAnalyticsInputPort.execute(ownerId, from, to);
                return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Merchant analytics fetched"));
        }

        @GetMapping("/merchant/top-products")
        @PreAuthorize("hasAuthority('ROLE_MERCHANT')")
        @Operation(summary = "Top products by revenue for merchant")
        public ResponseEntity<ApiResponse<List<TopProductResponse>>> merchantTopProducts(
                        @CurrentMerchantId String ownerId,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        @RequestParam(defaultValue = "5") @Min(1) @Max(100) int limit) {
                List<TopProductResult> result = getTopProductsInputPort.execute(ownerId, from, to, limit);
                return ResponseEntity.ok(ApiResponse.success(dtoMapper.toTopProductResponses(result), "Top products fetched"));
        }

        @GetMapping("/admin")
        @PreAuthorize("hasAnyAuthority('ROLE_SYSTEM_ADMIN','ROLE_CS_ADMIN')")
        @Operation(summary = "List all orders (platform admin)")
        public ResponseEntity<ApiResponse<List<OrderResponse>>> listForAdmin(
                        @RequestParam(required = false) String status,
                        @RequestParam(required = false) String merchantId,
                        @RequestParam(required = false) String search,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
                OrderPageResult result = adminListOrdersInputPort.execute(status, merchantId, search, page, size);
                List<OrderResponse> responses = result.content().stream()
                                .map(dtoMapper::toResponse)
                                .toList();
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(page, size, result.totalElements()),
                                "Orders fetched"));
        }

        @GetMapping("/admin/analytics")
        @PreAuthorize("hasAuthority('ROLE_SYSTEM_ADMIN')")
        @Operation(summary = "Platform-wide order analytics (sysadmin)")
        public ResponseEntity<ApiResponse<PlatformOrderAnalyticsResponse>> platformAnalytics(
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
                PlatformOrderAnalyticsResult result = getPlatformOrderAnalyticsInputPort.execute(from, to);
                return ResponseEntity.ok(ApiResponse.success(dtoMapper.toResponse(result), "Platform analytics fetched"));
        }

        @GetMapping("/{orderId}")
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "Get order")
        public ResponseEntity<ApiResponse<OrderResponse>> get(
                        @CurrentUserId String userId,
                        @PathVariable String orderId) {
                OrderResponse response = dtoMapper.toResponse(getOrderInputPort.execute(orderId, userId));
                return ResponseEntity.ok(ApiResponse.success(response, "Order fetched"));
        }

        @GetMapping
        @PreAuthorize("isAuthenticated()")
        @Operation(summary = "List my orders")
        public ResponseEntity<ApiResponse<List<OrderResponse>>> listMine(
                        @CurrentUserId String userId,
                        @RequestParam(required = false) String status,
                        @RequestParam(defaultValue = "0") @Min(0) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
                OrderPageResult result = listOrdersInputPort.executePaged(
                                userId, "USER", status, null, null, null, page, limit);
                List<OrderResponse> responses = result.content().stream()
                                .map(dtoMapper::toResponse)
                                .toList();
                return ResponseEntity.ok(ApiResponse.successWithPaging(
                                responses,
                                PageMetadata.of(page, limit, result.totalElements()),
                                "Orders fetched"));
        }
}
