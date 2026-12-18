package com.aionn.ordering.infrastructure.integration.cart;

import com.aionn.ordering.application.policy.VoucherSlotPolicy;
import com.aionn.ordering.application.port.out.CartPersistencePort;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.domain.model.Cart;
import com.aionn.ordering.infrastructure.persistence.repository.CartRepository;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
@Transactional
public class OrderingCartAdapter implements CartOperationsPort {

    private final CartPersistencePort cartPersistencePort;
    private final CartRepository cartRepository;
    private final EventPublisher eventPublisher;
    private final Clock clock;
    private final VoucherGateway voucherGateway;

    @Override
    public CartSnapshot getOrCreateCart(String cartId, String userId) {
        Optional<Cart> existing = cartPersistencePort.findById(cartId);
        if (existing.isPresent()) {
            return toSnapshot(existing.get());
        }
        Instant now = clock.instant();
        Cart cart = cartPersistencePort.findOrCreate(cartId, userId, now);
        return toSnapshot(cart);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CartSnapshot> findCartById(String cartId) {
        return cartPersistencePort.findById(cartId).map(this::toSnapshot);
    }

    @Override
    public CartSnapshot saveCartItems(String cartId, String userId, Map<String, Integer> skuQuantities) {
        Instant now = clock.instant();
        Cart cart = cartPersistencePort.findByIdForUpdate(cartId)
                .orElseGet(() -> cartPersistencePort.findOrCreate(cartId, userId, now));

        cart.replaceItems(skuQuantities, now);
        Cart saved = cartPersistencePort.save(cart);
        eventPublisher.publish(cart.pullEvents());
        return toSnapshot(saved);
    }

    @Override
    public CartSnapshot applyVoucher(String cartId, String userId, String voucherCode) {
        Instant now = clock.instant();
        Cart cart = loadOrCreateForUpdate(cartId, userId, now);
        if (voucherCode == null || voucherCode.isBlank()) {
            cart.removeVoucher(now);
        } else {
            cart.applyVoucher(voucherCode.trim(), now);
        }
        Cart saved = cartPersistencePort.save(cart);
        eventPublisher.publish(cart.pullEvents());
        return toSnapshot(saved);
    }

    @Override
    public CartSnapshot applyVoucherCodes(String cartId, String userId, List<String> voucherCodes) {
        Instant now = clock.instant();
        VoucherSlotPolicy.Slots slots = VoucherSlotPolicy.classify(voucherCodes, voucherGateway::describe);
        Cart cart = loadOrCreateForUpdate(cartId, userId, now);
        cart.applyVouchers(slots.platformVoucherCode(), slots.shopVoucherCode(),
                slots.shippingVoucherCode(), now);
        Cart saved = cartPersistencePort.save(cart);
        eventPublisher.publish(cart.pullEvents());
        return toSnapshot(saved);
    }

    @Override
    public CartSnapshot clearCart(String cartId, String userId) {
        Instant now = clock.instant();
        Cart cart = loadOrCreateForUpdate(cartId, userId, now);

        cart.clear("ucp_cart_cancel", now);
        Cart saved = cartPersistencePort.save(cart);
        eventPublisher.publish(cart.pullEvents());
        return toSnapshot(saved);
    }

    private Cart loadOrCreateForUpdate(String cartId, String userId, Instant now) {
        return cartPersistencePort.findByIdForUpdate(cartId)
                .orElseGet(() -> cartPersistencePort.findOrCreate(cartId, userId, now));
    }

    @Override
    @Transactional
    public void removeSkuFromCarts(java.util.Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return;
        }
        cartRepository.deleteItemsBySkuIds(skuIds);
    }

    private CartSnapshot toSnapshot(Cart cart) {
        return new CartSnapshot(
                cart.getCartId(),
                cart.getUserId(),
                cart.getItems(),
                cart.getVoucherCode(),
                cart.getShopVoucherCode(),
                cart.getShippingVoucherCode(),
                cart.getCreatedAt(),
                cart.getUpdatedAt());
    }
}
