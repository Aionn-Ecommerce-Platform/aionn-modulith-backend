package com.aionn.ordering.application.policy;

import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.ordering.application.port.out.VoucherGateway.VoucherInfo;
import com.aionn.ordering.domain.exception.OrderingException;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherSlotPolicyTest {

    private static final VoucherInfo PLATFORM = new VoucherInfo(true, null, false);
    private static final VoucherInfo SHOP = new VoucherInfo(true, "merchant-1", false);
    private static final VoucherInfo SHIPPING = new VoucherInfo(true, null, true);
    private static final VoucherInfo SHOP_SHIPPING = new VoucherInfo(true, "merchant-1", true);
    private static final VoucherInfo NOT_FOUND = new VoucherInfo(false, null, false);

    private static final Map<String, VoucherInfo> VOUCHERS = Map.of(
            "PLATFORM", PLATFORM,
            "SHOP", SHOP,
            "SHIPPING", SHIPPING,
            "SHOP_SHIPPING", SHOP_SHIPPING,
            "MISSING", NOT_FOUND);

    private final Function<String, VoucherInfo> lookup = VOUCHERS::get;

    @Test
    void emptyAndNullCodesProduceEmptySlots() {
        VoucherSlotPolicy.Slots fromNull = VoucherSlotPolicy.classify(null, lookup);
        VoucherSlotPolicy.Slots fromEmpty = VoucherSlotPolicy.classify(List.of(), lookup);

        assertThat(fromNull.codes()).isEmpty();
        assertThat(fromEmpty.codes()).isEmpty();
        assertThat(VoucherSlotPolicy.Slots.empty().codes()).isEmpty();
    }

    @Test
    void skipsNullAndBlankEntries() {
        VoucherSlotPolicy.Slots slots = VoucherSlotPolicy.classify(
                Arrays.asList(null, " ", "\t", " PLATFORM "), lookup);

        assertThat(slots.platformVoucherCode()).isEqualTo("PLATFORM");
        assertThat(slots.codes()).containsExactly("PLATFORM");
    }

    @Test
    void classifiesAllThreeSlotsAndReturnsCodesInOrder() {
        VoucherSlotPolicy.Slots slots = VoucherSlotPolicy.classify(
                List.of("SHIPPING", "SHOP", "PLATFORM"), lookup);

        assertThat(slots.platformVoucherCode()).isEqualTo("PLATFORM");
        assertThat(slots.shopVoucherCode()).isEqualTo("SHOP");
        assertThat(slots.shippingVoucherCode()).isEqualTo("SHIPPING");
        assertThat(slots.codes()).containsExactly("PLATFORM", "SHOP", "SHIPPING");
    }

    @Test
    void normalizesSlotRecordAndOmitsBlankValuesFromCodes() {
        VoucherSlotPolicy.Slots slots = new VoucherSlotPolicy.Slots(" PLATFORM ", " ", null);

        assertThat(slots.platformVoucherCode()).isEqualTo("PLATFORM");
        assertThat(slots.shopVoucherCode()).isNull();
        assertThat(slots.shippingVoucherCode()).isNull();
        assertThat(slots.codes()).containsExactly("PLATFORM");

        VoucherSlotPolicy.Slots blank = new VoucherSlotPolicy.Slots("", null, "  ");
        assertThat(blank.codes()).isEmpty();
    }

    @Test
    void rejectsDuplicateCodesAfterTrimming() {
        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("PLATFORM", " PLATFORM "), lookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Duplicate voucher code");
    }

    @Test
    void rejectsNullLookupAndMissingVoucher() {
        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("UNKNOWN"), code -> null))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("voucher-not-found");
        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("MISSING"), lookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("voucher-not-found");
    }

    @Test
    void rejectsShopFreeShippingVoucher() {
        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("SHOP_SHIPPING"), lookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Shop free-shipping vouchers are not supported");
    }

    @Test
    void rejectsSecondShippingVoucher() {
        VoucherInfo secondShipping = SHIPPING;
        Function<String, VoucherInfo> customLookup = code -> "SHIP2".equals(code) ? secondShipping : lookup.apply(code);

        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("SHIPPING", "SHIP2"), customLookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Only one shipping voucher");
    }

    @Test
    void rejectsSecondShopVoucher() {
        Function<String, VoucherInfo> customLookup = code -> "SHOP2".equals(code) ? SHOP : lookup.apply(code);

        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("SHOP", "SHOP2"), customLookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Only one shop voucher");
    }

    @Test
    void rejectsSecondPlatformVoucher() {
        Function<String, VoucherInfo> customLookup = code -> "PLAT2".equals(code) ? PLATFORM : lookup.apply(code);

        assertThatThrownBy(() -> VoucherSlotPolicy.classify(List.of("PLATFORM", "PLAT2"), customLookup))
                .isInstanceOf(OrderingException.class)
                .hasMessageContaining("Only one platform voucher");
    }
}
