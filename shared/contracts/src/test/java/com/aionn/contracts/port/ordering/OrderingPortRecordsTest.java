package com.aionn.contracts.port.ordering;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OrderingPortRecordsTest {

    private static final Instant NOW = Instant.parse("2026-08-05T10:00:00Z");

    @Test
    void cartSnapshotHandlesNullItemsAndEmptyVoucherCodes() {
        CartOperationsPort.CartSnapshot snapshot = new CartOperationsPort.CartSnapshot(
                "cart-1", "user-1", null, null, null, null, NOW, NOW);

        assertThat(snapshot.items()).isEmpty();
        assertThat(snapshot.voucherCodes()).isEmpty();
    }

    @Test
    void cartSnapshotSkipsBlankVoucherCodes() {
        CartOperationsPort.CartSnapshot snapshot = new CartOperationsPort.CartSnapshot(
                "cart-1", "user-1", Map.of(), "", " ", "\t", NOW, NOW);

        assertThat(snapshot.voucherCodes()).isEmpty();
    }

    @Test
    void cartSnapshotReturnsAllNonBlankVoucherCodesInSlotOrder() {
        CartOperationsPort.CartSnapshot snapshot = new CartOperationsPort.CartSnapshot(
                "cart-1", "user-1", Map.of("sku-1", 1), "PLATFORM", "SHOP", "SHIPPING", NOW, NOW);

        assertThat(snapshot.voucherCodes()).containsExactly("PLATFORM", "SHOP", "SHIPPING");
    }

    @Test
    void cartSnapshotLegacyConstructorLeavesShopAndShippingEmpty() {
        CartOperationsPort.CartSnapshot snapshot = new CartOperationsPort.CartSnapshot(
                "cart-1", "user-1", Map.of("sku-1", 1), "PLATFORM", NOW, NOW);

        assertThat(snapshot.voucherCode()).isEqualTo("PLATFORM");
        assertThat(snapshot.shopVoucherCode()).isNull();
        assertThat(snapshot.shippingVoucherCode()).isNull();
        assertThat(snapshot.voucherCodes()).containsExactly("PLATFORM");
    }

    @Test
    void quoteRequestCopiesVoucherCodesAndSupportsLegacyConstructor() {
        List<String> codes = new java.util.ArrayList<>(List.of("PLATFORM"));
        CheckoutQuotePort.QuoteRequest request = new CheckoutQuotePort.QuoteRequest(
                "user-1", List.of(), "VND", null, null, codes, "order-1");
        codes.add("SHOP");

        assertThat(request.voucherCodes()).containsExactly("PLATFORM");
        assertThat(request.orderId()).isEqualTo("order-1");

        CheckoutQuotePort.QuoteRequest withoutCodes = new CheckoutQuotePort.QuoteRequest(
                "user-1", List.of(), "VND", "PLATFORM", null);
        assertThat(withoutCodes.voucherCodes()).isNull();
        assertThat(withoutCodes.orderId()).isNull();

        CheckoutQuotePort.QuoteRequest nullCodes = new CheckoutQuotePort.QuoteRequest(
                "user-1", List.of(), "VND", null, null, null, null);
        assertThat(nullCodes.voucherCodes()).isNull();
    }

    @Test
    void quoteCopiesLinesAndAppliedDiscountsAndSupportsLegacyConstructors() {
        var line = new CheckoutQuotePort.LinePrice("sku-1", 1000, 1000);
        var discount = new CheckoutQuotePort.AppliedDiscount("PLATFORM", 100, false);
        List<CheckoutQuotePort.LinePrice> lines = new java.util.ArrayList<>(List.of(line));
        List<CheckoutQuotePort.AppliedDiscount> discounts = new java.util.ArrayList<>(List.of(discount));

        CheckoutQuotePort.Quote quote = new CheckoutQuotePort.Quote(
                "VND", 1000, 0, 100, 900, lines, discounts);
        lines.clear();
        discounts.clear();

        assertThat(quote.lines()).containsExactly(line);
        assertThat(quote.appliedDiscounts()).containsExactly(discount);

        CheckoutQuotePort.Quote nullLists = new CheckoutQuotePort.Quote(
                "VND", 1000, 0, 0, 1000, null, null);
        assertThat(nullLists.lines()).isEmpty();
        assertThat(nullLists.appliedDiscounts()).isEmpty();

        CheckoutQuotePort.Quote withLines = new CheckoutQuotePort.Quote(
                "VND", 1000, 0, 0, 1000, List.of(line));
        assertThat(withLines.lines()).containsExactly(line);
        assertThat(withLines.appliedDiscounts()).isEmpty();

        CheckoutQuotePort.Quote minimal = new CheckoutQuotePort.Quote("VND", 1000, 0, 0, 1000);
        assertThat(minimal.lines()).isEmpty();
        assertThat(minimal.appliedDiscounts()).isEmpty();
    }

    @Test
    void placeCommandCopiesVoucherCodesAndSupportsLegacyConstructors() {
        List<String> codes = new java.util.ArrayList<>(List.of("PLATFORM"));
        OrderPlacementPort.PlaceCommand command = new OrderPlacementPort.PlaceCommand(
                "user-1", List.of(), null, "pm-1", "VND", null, "idem-1", codes);
        codes.add("SHOP");

        assertThat(command.voucherCodes()).containsExactly("PLATFORM");
        assertThat(command.idempotencyKey()).isEqualTo("idem-1");

        OrderPlacementPort.PlaceCommand nullCodes = new OrderPlacementPort.PlaceCommand(
                "user-1", List.of(), null, "pm-1", "VND", null, null, null);
        assertThat(nullCodes.voucherCodes()).isNull();

        OrderPlacementPort.PlaceCommand legacySixArg = new OrderPlacementPort.PlaceCommand(
                "user-1", List.of(), null, "pm-1", "VND", null);
        assertThat(legacySixArg.idempotencyKey()).isNull();
        assertThat(legacySixArg.voucherCodes()).isNull();

        OrderPlacementPort.PlaceCommand legacySevenArg = new OrderPlacementPort.PlaceCommand(
                "user-1", List.of(), null, "pm-1", "VND", null, "idem-2");
        assertThat(legacySevenArg.idempotencyKey()).isEqualTo("idem-2");
        assertThat(legacySevenArg.voucherCodes()).isNull();
    }
}
