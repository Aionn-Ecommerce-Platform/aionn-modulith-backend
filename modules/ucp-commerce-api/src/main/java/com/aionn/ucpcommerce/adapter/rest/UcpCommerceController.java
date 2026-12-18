package com.aionn.ucpcommerce.adapter.rest;

import com.aionn.contracts.port.catalog.CatalogQueryPort;
import com.aionn.contracts.port.catalog.PricingQueryPort;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.aionn.contracts.port.identity.AgentCredentialPort;
import com.aionn.contracts.port.identity.UserRoleQueryPort;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import com.aionn.contracts.port.ordering.CheckoutQuotePort;
import com.aionn.contracts.port.ordering.OrderPlacementPort;
import com.aionn.contracts.port.ordering.OrderSnapshotQueryPort;
import com.aionn.contracts.port.payment.PaymentInitiatePort;
import com.aionn.contracts.port.payment.SavedPaymentMethodQueryPort;
import com.aionn.contracts.port.promotion.UserVoucherWalletQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/ucp")
@RequiredArgsConstructor
public class UcpCommerceController {

    private final CatalogQueryPort catalogQueryPort;
    private final PricingQueryPort pricingQueryPort;
    private final CartOperationsPort cartOperationsPort;
    private final CheckoutQuotePort checkoutQuotePort;
    private final OrderPlacementPort orderPlacementPort;
    private final OrderSnapshotQueryPort orderSnapshotQueryPort;
    private final AddressLookupPort addressLookupPort;
    private final AgentCredentialPort agentCredentialPort;
    private final UserRoleQueryPort userRoleQueryPort;
    private final PaymentInitiatePort paymentInitiatePort;
    private final SavedPaymentMethodQueryPort savedPaymentMethodQueryPort;
    private final UserVoucherWalletQueryPort userVoucherWalletQueryPort;

    @PostMapping("/catalog/search")
    public List<CatalogQueryPort.ProductView> search(@RequestBody CatalogQueryPort.SearchCriteria criteria) {
        return catalogQueryPort.search(criteria);
    }

    @GetMapping("/catalog/{id}")
    public ResponseEntity<CatalogQueryPort.ProductView> findCatalogItem(@PathVariable String id) {
        return catalogQueryPort.findByProductOrSkuId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/catalog/lookup")
    public CatalogQueryPort.LookupResult lookup(@RequestBody List<String> ids) {
        return catalogQueryPort.lookupByProductOrSkuIds(ids);
    }

    @PostMapping("/pricing/resolve")
    public Map<String, PricingQueryPort.SkuPricing> resolvePricing(@RequestBody List<String> skuIds) {
        return pricingQueryPort.resolvePricing(skuIds);
    }

    @GetMapping("/carts/{cartId}")
    public ResponseEntity<CartOperationsPort.CartSnapshot> findCart(@PathVariable String cartId) {
        return cartOperationsPort.findCartById(cartId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/carts/{cartId}")
    public CartOperationsPort.CartSnapshot saveCart(@PathVariable String cartId,
            @RequestBody CartSaveRequest request) {
        return cartOperationsPort.saveCartItems(cartId, request.userId(), request.items());
    }

    @PostMapping("/carts/{cartId}/voucher")
    public CartOperationsPort.CartSnapshot applyCartVoucher(@PathVariable String cartId,
            @RequestBody CartVoucherRequest request) {
        return cartOperationsPort.applyVoucher(cartId, request.userId(), request.voucherCode());
    }

    @PostMapping("/carts/{cartId}/vouchers")
    public CartOperationsPort.CartSnapshot applyCartVouchers(@PathVariable String cartId,
            @RequestBody CartVouchersRequest request) {
        return cartOperationsPort.applyVoucherCodes(cartId, request.userId(), request.voucherCodes());
    }

    @DeleteMapping("/carts/{cartId}")
    public CartOperationsPort.CartSnapshot clearCart(@PathVariable String cartId,
            @RequestParam String userId) {
        return cartOperationsPort.clearCart(cartId, userId);
    }

    @PostMapping("/checkout/quote")
    public CheckoutQuotePort.Quote quote(@RequestBody CheckoutQuotePort.QuoteRequest request) {
        return checkoutQuotePort.quote(request);
    }

    @PostMapping("/orders/headless")
    public OrderPlacementPort.PlacedOrder placeOrder(@RequestBody OrderPlacementPort.PlaceCommand command) {
        return orderPlacementPort.placeHeadless(command);
    }

    @PostMapping("/payments/initiate-saved")
    public PaymentInitiatePort.TokenInitResult initiateSavedPayment(
            @RequestBody UcpSavedPaymentRequest request) {
        return paymentInitiatePort.initPaymentWithSavedMethod(
                request.orderId(),
                request.userId(),
                request.paymentMethodId(),
                request.gateway(),
                request.idempotencyKey(),
                request.returnUrl());
    }

    @GetMapping("/users/{userId}/payment-methods")
    public List<SavedPaymentMethodQueryPort.SavedPaymentMethod> listSavedPaymentMethods(
            @PathVariable String userId) {
        return savedPaymentMethodQueryPort.listVerifiedForUser(userId);
    }

    @GetMapping("/users/{userId}/vouchers")
    public UserVoucherWalletQueryPort.WalletPage listUserVouchers(
            @PathVariable String userId,
            @RequestParam(required = false) List<String> status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int limit) {
        return userVoucherWalletQueryPort.list(userId, status, page, limit);
    }

    @PostMapping("/payments/initiate-redirect")
    public PaymentInitiatePort.TokenInitResult initiateRedirectPayment(
            @RequestBody UcpRedirectPaymentRequest request) {
        return paymentInitiatePort.initRedirectPayment(
                request.orderId(),
                request.userId(),
                request.gateway(),
                request.idempotencyKey(),
                request.returnUrl());
    }

    @PostMapping("/payments/{paymentId}/sync")
    public PaymentInitiatePort.TokenInitResult syncPayment(@PathVariable String paymentId,
            @RequestParam String userId) {
        return paymentInitiatePort.syncTokenPayment(paymentId, userId);
    }

    @PostMapping("/payments/cancel-pending")
    public Map<String, Object> cancelPendingPayments(@RequestBody CancelPendingPaymentRequest request) {
        int failed = paymentInitiatePort.cancelPendingForOrder(
                request.orderId(), request.reasonCode(), request.reason());
        return Map.of("failed", failed);
    }

    @GetMapping("/orders/{orderId}")
    public ResponseEntity<OrderSnapshotQueryPort.OrderSnapshot> findOrder(@PathVariable String orderId) {
        return orderSnapshotQueryPort.findOrderById(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/address/resolve")
    public ResponseEntity<AddressLookupPort.ResolvedAddress> resolveAddress(
            @RequestParam String countryCode,
            @RequestParam String province,
            @RequestParam String locality) {
        return addressLookupPort.resolveByNames(countryCode, province, locality)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/agents/authenticate")
    public ResponseEntity<AgentCredentialPort.AgentCredential> authenticateAgent(
            @RequestHeader("X-UCP-Api-Key") String apiKey) {
        return agentCredentialPort.authenticate(apiKey)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    @GetMapping("/users/{userId}/roles/{role}")
    public Map<String, Boolean> hasRole(@PathVariable String userId, @PathVariable String role) {
        return Map.of("allowed", userRoleQueryPort.hasRole(userId, role));
    }

    public record CartSaveRequest(String userId, Map<String, Integer> items) {
    }

    public record CartVoucherRequest(String userId, String voucherCode) {
    }

    public record CartVouchersRequest(String userId, List<String> voucherCodes) {
    }

    public record UcpSavedPaymentRequest(String orderId, String userId, String paymentMethodId,
            String gateway, String idempotencyKey, String returnUrl) {
    }

    public record UcpRedirectPaymentRequest(String orderId, String userId, String gateway,
            String idempotencyKey, String returnUrl) {
    }

    public record CancelPendingPaymentRequest(String orderId, String reasonCode, String reason) {
    }
}
