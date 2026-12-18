package com.aionn.ordering.infrastructure.integration.cart;

import com.aionn.sharedkernel.domain.model.EventEnvelope;
import java.util.Collection;
import org.mockito.ArgumentMatchers;

import com.aionn.ordering.application.port.out.CartPersistencePort;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.domain.exception.OrderingException;
import com.aionn.ordering.domain.model.Cart;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderingCartAdapterTest {

    @Mock
    private CartPersistencePort cartPersistencePort;

    @Mock
    private EventPublisher eventPublisher;

    @Mock
    private com.aionn.ordering.infrastructure.persistence.repository.CartRepository cartRepository;

    @Mock
    private VoucherGateway voucherGateway;

    private Clock clock;
    private OrderingCartAdapter adapter;
    private final Instant now = Instant.parse("2026-09-18T10:00:00Z");

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(now, ZoneId.of("UTC"));
        adapter = new OrderingCartAdapter(cartPersistencePort, cartRepository, eventPublisher, clock,
                voucherGateway);
    }

    @Test
    void getOrCreateCartReturnsExistingCart() {
        Cart cart = Cart.create("cart-1", "user-1", now);
        cart.addItem("sku-1", 2, now);
        when(cartPersistencePort.findById("cart-1")).thenReturn(Optional.of(cart));

        CartOperationsPort.CartSnapshot snapshot = adapter.getOrCreateCart("cart-1", "user-1");

        assertThat(snapshot.cartId()).isEqualTo("cart-1");
        assertThat(snapshot.userId()).isEqualTo("user-1");
        assertThat(snapshot.items()).containsEntry("sku-1", 2);
    }

    @Test
    void getOrCreateCartCreatesWhenAbsent() {
        Cart newCart = Cart.create("cart-2", "user-2", now);
        when(cartPersistencePort.findById("cart-2")).thenReturn(Optional.empty());
        when(cartPersistencePort.findOrCreate("cart-2", "user-2", now)).thenReturn(newCart);

        CartOperationsPort.CartSnapshot snapshot = adapter.getOrCreateCart("cart-2", "user-2");

        assertThat(snapshot.cartId()).isEqualTo("cart-2");
        assertThat(snapshot.userId()).isEqualTo("user-2");
        assertThat(snapshot.items()).isEmpty();
    }

    @Test
    void findCartByIdReturnsPresentSnapshot() {
        Cart cart = Cart.create("cart-3", "user-3", now);
        when(cartPersistencePort.findById("cart-3")).thenReturn(Optional.of(cart));

        Optional<CartOperationsPort.CartSnapshot> result = adapter.findCartById("cart-3");

        assertThat(result).isPresent();
        assertThat(result.get().cartId()).isEqualTo("cart-3");
    }

    @Test
    void findCartByIdReturnsEmptyWhenNotFound() {
        when(cartPersistencePort.findById("cart-unknown")).thenReturn(Optional.empty());

        Optional<CartOperationsPort.CartSnapshot> result = adapter.findCartById("cart-unknown");

        assertThat(result).isEmpty();
    }

    @Test
    void saveCartItemsReplacesItemsAndSaves() {
        Cart cart = Cart.create("cart-4", "user-4", now);
        cart.addItem("old-sku", 1, now);
        when(cartPersistencePort.findByIdForUpdate("cart-4")).thenReturn(Optional.of(cart));
        when(cartPersistencePort.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartOperationsPort.CartSnapshot snapshot = adapter.saveCartItems("cart-4", "user-4", Map.of("new-sku", 3));

        assertThat(snapshot.items()).containsOnly(Map.entry("new-sku", 3));
        verify(cartPersistencePort).save(cart);
        verify(eventPublisher).publish(
                ArgumentMatchers.<Collection<EventEnvelope>>any());
    }

    @Test
    void applyVoucherCodesClassifiesPlatformShopAndShippingSlots() {
        Cart cart = Cart.create("cart-6", "user-6", now);
        when(cartPersistencePort.findByIdForUpdate("cart-6")).thenReturn(Optional.of(cart));
        when(cartPersistencePort.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(voucherGateway.describe("PLAT10")).thenReturn(new VoucherGateway.VoucherInfo(true, null, false));
        when(voucherGateway.describe("SHOP20")).thenReturn(new VoucherGateway.VoucherInfo(true, "merchant-1", false));
        when(voucherGateway.describe("SHIP30")).thenReturn(new VoucherGateway.VoucherInfo(true, null, true));

        CartOperationsPort.CartSnapshot snapshot = adapter.applyVoucherCodes("cart-6", "user-6",
                List.of("PLAT10", "SHOP20", "SHIP30"));

        assertThat(snapshot.voucherCode()).isEqualTo("PLAT10");
        assertThat(snapshot.shopVoucherCode()).isEqualTo("SHOP20");
        assertThat(snapshot.shippingVoucherCode()).isEqualTo("SHIP30");
        assertThat(snapshot.voucherCodes()).containsExactly("PLAT10", "SHOP20", "SHIP30");
    }

    @Test
    void applyVoucherCodesRejectsSecondCodeInSameSlot() {
        when(voucherGateway.describe("PLAT10")).thenReturn(new VoucherGateway.VoucherInfo(true, null, false));
        when(voucherGateway.describe("PLAT20")).thenReturn(new VoucherGateway.VoucherInfo(true, null, false));

        assertThatThrownBy(() -> adapter.applyVoucherCodes("cart-7", "user-7", List.of("PLAT10", "PLAT20")))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Only one platform voucher");
        verify(cartPersistencePort, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void saveCartItemsPreservesExistingVoucherSlots() {
        Cart cart = new Cart("cart-9", "user-9", Map.of("old-sku", 1), "PLAT10", "SHOP20", "SHIP30", now, now);
        when(cartPersistencePort.findByIdForUpdate("cart-9")).thenReturn(Optional.of(cart));
        when(cartPersistencePort.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartOperationsPort.CartSnapshot snapshot = adapter.saveCartItems("cart-9", "user-9", Map.of("new-sku", 2));

        assertThat(snapshot.items()).containsOnly(Map.entry("new-sku", 2));
        assertThat(snapshot.voucherCodes()).containsExactly("PLAT10", "SHOP20", "SHIP30");
    }

    @Test
    void applyVoucherCodesWithEmptyListClearsAllSlots() {
        Cart cart = new Cart("cart-8", "user-8", Map.of("sku-1", 1), "PLAT10", "SHOP20", "SHIP30", now, now);
        when(cartPersistencePort.findByIdForUpdate("cart-8")).thenReturn(Optional.of(cart));
        when(cartPersistencePort.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartOperationsPort.CartSnapshot snapshot = adapter.applyVoucherCodes("cart-8", "user-8", List.of());

        assertThat(snapshot.voucherCodes()).isEmpty();
    }

    @Test
    void clearCartRemovesAllItems() {
        Cart cart = new Cart("cart-5", "user-5", Map.of("sku-1", 5), "PLAT10", null, null, now, now);
        when(cartPersistencePort.findByIdForUpdate("cart-5")).thenReturn(Optional.of(cart));
        when(cartPersistencePort.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartOperationsPort.CartSnapshot snapshot = adapter.clearCart("cart-5", "user-5");

        assertThat(snapshot.items()).isEmpty();
        assertThat(snapshot.voucherCodes()).isEmpty();
        verify(cartPersistencePort).save(cart);
        verify(eventPublisher).publish(
                ArgumentMatchers.<Collection<EventEnvelope>>any());
    }
}
