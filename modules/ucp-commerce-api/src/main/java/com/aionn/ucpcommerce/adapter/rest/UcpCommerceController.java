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
}
