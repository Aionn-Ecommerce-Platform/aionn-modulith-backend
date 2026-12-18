package com.aionn.ordering.infrastructure.integration.order;

import com.aionn.contracts.port.ordering.CheckoutQuotePort;
import com.aionn.ordering.application.policy.VoucherSlotPolicy;
import com.aionn.ordering.application.port.out.CatalogPricingGateway;
import com.aionn.ordering.application.port.out.ShippingGateway;
import com.aionn.ordering.application.port.out.VoucherGateway;
import com.aionn.sharedkernel.util.MoneyMinorUnits;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class OrderingCheckoutQuoteAdapter implements CheckoutQuotePort {

    private final CatalogPricingGateway pricingGateway;
    private final ShippingGateway shippingGateway;
    private final VoucherGateway voucherGateway;

    @Override
    public Quote quote(QuoteRequest request) {
        List<String> skuIds = request.lines().stream().map(Line::skuId).toList();
        Map<String, CatalogPricingGateway.SkuPricing> pricing = pricingGateway.resolve(skuIds);
        if (pricing.isEmpty()) {
            return new Quote(request.currency(), 0L, 0L, 0L, 0L);
        }

        String currency = request.currency();
        String merchantId = null;
        BigDecimal subtotal = BigDecimal.ZERO;
        List<ShippingGateway.Parcel> parcels = new ArrayList<>();
        List<CheckoutQuotePort.LinePrice> linePrices = new ArrayList<>();

        for (Line line : request.lines()) {
            CatalogPricingGateway.SkuPricing sku = pricing.get(line.skuId());
            if (sku == null || !sku.active() || sku.price() == null) {
                return new Quote(currency, 0L, 0L, 0L, 0L);
            }
            if (merchantId == null) {
                merchantId = sku.merchantId();
            } else if (!merchantId.equals(sku.merchantId())) {
                // UCP orders are single-merchant; a mixed quote cannot be priced reliably.
                return new Quote(currency, 0L, 0L, 0L, 0L);
            }
            subtotal = subtotal.add(sku.price().multiply(BigDecimal.valueOf(line.qty())));
            linePrices.add(new CheckoutQuotePort.LinePrice(
                    line.skuId(),
                    MoneyMinorUnits.toMinorUnits(sku.price(), currency),
                    MoneyMinorUnits.toMinorUnits(
                            sku.price().multiply(BigDecimal.valueOf(line.qty())), currency)));
            CatalogPricingGateway.SkuPricing.Parcel parcel = sku.parcel();
            if (parcel != null && parcel.hasWeight()) {
                parcels.add(new ShippingGateway.Parcel(
                        line.skuId(),
                        parcel.weightGram() * line.qty(),
                        parcel.lengthCm(),
                        parcel.widthCm(),
                        parcel.heightCm(),
                        line.qty()));
            }
        }
        if (merchantId == null) {
            return new Quote(currency, 0L, 0L, 0L, 0L);
        }

        com.aionn.ordering.domain.valueobject.ShippingAddress address = request.address() == null ? null
                : new com.aionn.ordering.domain.valueobject.ShippingAddress(
                        request.address().addressId(),
                        request.address().contactName(),
                        request.address().phone(),
                        request.address().addressLine(),
                        request.address().wardCode(),
                        request.address().districtCode(),
                        request.address().provinceCode(),
                        request.address().countryCode());

        BigDecimal shipping = BigDecimal.ZERO;
        if (address != null && !parcels.isEmpty()) {
            try {
                shipping = shippingGateway
                        .quote("ucp-quote", merchantId, address, currency, parcels, subtotal)
                        .fee();
            } catch (RuntimeException ex) {
                // Quoting is best-effort; the checkout response still carries the merchandise
                // subtotal and completion returns the authoritative total.
                shipping = BigDecimal.ZERO;
            }
        }

        List<String> categoryIds = pricing.values().stream()
                .flatMap(sku -> sku.categoryIds() == null ? Stream.<String>empty() : sku.categoryIds().stream())
                .distinct()
                .toList();

        List<CheckoutQuotePort.AppliedDiscount> applied = new ArrayList<>();
        BigDecimal totalDiscount = BigDecimal.ZERO;
        List<String> voucherCodes = request.voucherCodes() != null && !request.voucherCodes().isEmpty()
                ? request.voucherCodes()
                : (request.voucherCode() == null || request.voucherCode().isBlank()
                        ? List.of()
                        : List.of(request.voucherCode()));
        if (!voucherCodes.isEmpty()) {
            try {
                VoucherSlotPolicy.Slots slots = VoucherSlotPolicy.classify(
                        voucherCodes, voucherGateway::describe);
                BigDecimal goodsDiscount = previewGoodsVoucher(request.userId(), merchantId,
                        slots.platformVoucherCode(), request.orderId(), subtotal, currency, categoryIds, applied);
                BigDecimal shopBase = subtotal.subtract(goodsDiscount).max(BigDecimal.ZERO);
                goodsDiscount = goodsDiscount.add(previewGoodsVoucher(request.userId(), merchantId,
                        slots.shopVoucherCode(), request.orderId(), shopBase, currency, categoryIds, applied));
                BigDecimal shippingDiscount = previewShippingVoucher(request.userId(), merchantId,
                        slots.shippingVoucherCode(), request.orderId(), subtotal, shipping, currency,
                        categoryIds, applied);
                totalDiscount = goodsDiscount.add(shippingDiscount);
            } catch (RuntimeException ex) {
                // Invalid or ambiguous voucher selections must not break the price preview; the
                // completion path rejects them with an explicit error.
                applied = new ArrayList<>();
                totalDiscount = BigDecimal.ZERO;
            }
        }

        long subtotalMinor = MoneyMinorUnits.toMinorUnits(subtotal, currency);
        long shippingMinor = MoneyMinorUnits.toMinorUnits(shipping, currency);
        long discountMinor = MoneyMinorUnits.toMinorUnits(totalDiscount, currency);
        long maxDiscount = subtotalMinor + shippingMinor;
        if (discountMinor > maxDiscount) {
            discountMinor = maxDiscount;
        }
        if (discountMinor < 0) {
            discountMinor = 0;
        }
        long totalMinor = subtotalMinor + shippingMinor - discountMinor;
        return new Quote(currency, subtotalMinor, shippingMinor, discountMinor, totalMinor,
                linePrices, applied);
    }

    private BigDecimal previewGoodsVoucher(String userId, String merchantId, String code, String orderId,
            BigDecimal base, String currency, List<String> categoryIds,
            List<CheckoutQuotePort.AppliedDiscount> applied) {
        if (code == null || base.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        VoucherGateway.Discount discount = voucherGateway.preview(
                userId, merchantId, code, orderId, base, currency, categoryIds);
        if (discount == null || !discount.valid() || discount.freeShipping() || discount.amount() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = discount.amount().min(base).max(BigDecimal.ZERO);
        if (amount.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        applied.add(new CheckoutQuotePort.AppliedDiscount(
                code, MoneyMinorUnits.toMinorUnits(amount, currency), false));
        return amount;
    }

    private BigDecimal previewShippingVoucher(String userId, String merchantId, String code, String orderId,
            BigDecimal subtotal, BigDecimal shipping, String currency, List<String> categoryIds,
            List<CheckoutQuotePort.AppliedDiscount> applied) {
        if (code == null || shipping.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        VoucherGateway.Discount discount = voucherGateway.preview(
                userId, merchantId, code, orderId, subtotal, currency, categoryIds);
        if (discount == null || !discount.valid() || !discount.freeShipping() || discount.amount() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal amount = discount.amount().min(shipping).max(BigDecimal.ZERO);
        if (amount.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        applied.add(new CheckoutQuotePort.AppliedDiscount(
                code, MoneyMinorUnits.toMinorUnits(amount, currency), true));
        return amount;
    }
}
