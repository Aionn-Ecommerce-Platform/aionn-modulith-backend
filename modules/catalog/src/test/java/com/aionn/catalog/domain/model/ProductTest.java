package com.aionn.catalog.domain.model;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashMap;

import com.aionn.catalog.domain.event.ProductEvents;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.sharedkernel.domain.model.EventEnvelope;
import com.aionn.sharedkernel.domain.vo.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

class ProductTest {

    private static final String PRODUCT_ID = "01HZPRD0000000000000000001";
    private static final String MERCHANT_ID = "01HZMER0000000000000000001";
    private static final ProductVariant.ParcelDimensions PARCEL =
            new ProductVariant.ParcelDimensions(500, BigDecimal.valueOf(15),
                    BigDecimal.valueOf(10), BigDecimal.valueOf(5));

    private Product publishableProduct() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.categorize(List.of("cat-1"), FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), PARCEL, FIXED);
        product.pullEvents();
        return product;
    }

    @Test
    void createInitializesAsDraft() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.DRAFT);
        assertThat(product.pullEvents()).hasSize(1);
    }

    @Test
    void createRejectsBlankName() {
        assertThatThrownBy(() -> Product.create(PRODUCT_ID, MERCHANT_ID, " ", FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void ensureOwnedByRejectsMismatch() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        assertThatThrownBy(() -> product.ensureOwnedBy("other-merchant"))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_FORBIDDEN.getCode());
    }

    @Test
    void defineVariantAddsSku() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.pullEvents();

        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThat(product.variants()).hasSize(1);
        assertThat(product.findVariant("sku-1")).isPresent();
    }

    @Test
    void defineVariantTreatsMissingAttributesAsEmptyInsteadOfFailingWhilePublishing() {
        // A single-SKU item has no attributes, and callers express that either as an empty map or by
        // omitting the field. The variant stored fine but the event copied the raw argument, so the
        // omitted form threw halfway through: the write succeeded and the request still came back 500.
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.pullEvents();

        product.defineVariant("sku-1", null,
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThat(product.findVariant("sku-1")).isPresent();
        assertThat(product.findVariant("sku-1").orElseThrow().attributeValues()).isEmpty();
        assertThat(product.pullEvents())
                .hasSize(1)
                .first()
                .extracting(EventEnvelope::payload)
                .isInstanceOf(ProductEvents.ProductVariantDefined.class)
                .extracting(event -> ((ProductEvents.ProductVariantDefined) event).attributeValues())
                .isEqualTo(Map.of());
    }

    @Test
    void defineVariantRejectsNullAttributeValueBeforeMutatingProduct() {
        Product product = publishableProduct();
        var originalVariants = List.copyOf(product.variants());
        var originalUpdatedAt = product.getUpdatedAt();
        Map<String, String> attributeValues = new HashMap<>();
        attributeValues.put("color", null);
        Money price = Money.of(new BigDecimal("12.00"), "VND");
        var laterClock = Clock.fixed(
                originalUpdatedAt.plusSeconds(60), ZoneOffset.UTC);

        assertThatThrownBy(() -> product.defineVariant("sku-2", attributeValues, price, laterClock))
                .isInstanceOf(NullPointerException.class);

        assertThat(product.variants()).containsExactlyElementsOf(originalVariants);
        assertThat(product.getUpdatedAt()).isEqualTo(originalUpdatedAt);
        assertThat(product.pullEvents()).isEmpty();
    }

    @Test
    void defineVariantRejectsDuplicateSkuId() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThatThrownBy(() -> product.defineVariant("sku-1", Map.of("color", "blue"),
                Money.of(new BigDecimal("12.00"), "VND"), FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_VARIANT_DUPLICATE.getCode());
    }

    @Test
    void defineVariantRejectsDuplicateAttributeCombination() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThatThrownBy(() -> product.defineVariant("sku-2", Map.of("color", "red"),
                Money.of(new BigDecimal("12.00"), "VND"), FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_VARIANT_DUPLICATE.getCode());
    }

    @Test
    void changeVariantPriceUpdatesSku() {
        Product product = publishableProduct();

        product.changeVariantPrice("sku-1", Money.of(new BigDecimal("20.00"), "VND"), FIXED);

        assertThat(product.findVariant("sku-1").orElseThrow().price().amount())
                .isEqualByComparingTo(new BigDecimal("20.00"));
    }

    @Test
    void changeVariantPriceThrowsWhenSkuNotFound() {
        Product product = publishableProduct();

        assertThatThrownBy(() -> product.changeVariantPrice("missing",
                Money.of(new BigDecimal("20.00"), "VND"), FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_VARIANT_NOT_FOUND.getCode());
    }

    @Test
    void assignBrandSetsBrandId() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.pullEvents();

        product.assignBrand("brand-1", FIXED);

        assertThat(product.getBrandId()).isEqualTo("brand-1");
    }

    @Test
    void categorizeRejectsEmptyList() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        assertThatThrownBy(() -> product.categorize(List.of(), FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_CATEGORY_REQUIRED.getCode());
    }

    @Test
    void publishSetsStatusPublishedWhenRequirementsMet() {
        Product product = publishableProduct();

        product.publish("admin-1", FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
    }

    @Test
    void publishRejectsWhenNoVariants() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.categorize(List.of("cat-1"), FIXED);

        assertThatThrownBy(() -> product.publish("admin-1", FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS.getCode());
    }

    @Test
    void publishRejectsWhenNoCategories() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThatThrownBy(() -> product.publish("admin-1", FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS.getCode());
    }

    @Test
    void publishRejectsVariantMissingShippingWeight() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.categorize(List.of("cat-1"), FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"), FIXED);

        assertThatThrownBy(() -> product.publish("admin-1", FIXED))
                .isInstanceOf(CatalogException.class)
                .hasMessageContaining("shipping weight")
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS.getCode());
    }

    @Test
    void defineVariantRejectsIncompleteParcelBox() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.categorize(List.of("cat-1"), FIXED);

        assertThatThrownBy(() -> product.defineVariant("sku-1", Map.of("color", "red"),
                Money.of(new BigDecimal("10.00"), "VND"),
                new ProductVariant.ParcelDimensions(500, BigDecimal.TEN, null, null), FIXED))
                .isInstanceOf(CatalogException.class)
                .hasMessageContaining("parcel dimensions")
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void deactivateTransitionsToHidden() {
        Product product = publishableProduct();
        product.publish("admin-1", FIXED);
        product.pullEvents();

        product.deactivate("policy", FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.HIDDEN);
    }

    @Test
    void restoreTransitionsBackToPublished() {
        Product product = publishableProduct();
        product.publish("admin-1", FIXED);
        product.deactivate("policy", FIXED);
        product.pullEvents();

        product.restore(FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
    }

    @Test
    void rejectTransitionsFromPendingReview() {
        Product product = publishableProduct();
        product.submitForReview(MERCHANT_ID, FIXED);
        product.pullEvents();

        product.reject("admin-1", "IMG_ISSUE", "Missing photos", FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.REJECTED);
    }

    @Test
    void rejectedProductCanBeResubmittedForReview() {
        Product product = publishableProduct();
        product.submitForReview(MERCHANT_ID, FIXED);
        product.reject("admin-1", "IMG_ISSUE", "Missing photos", FIXED);
        product.pullEvents();

        product.submitForReview(MERCHANT_ID, FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.PENDING_REVIEW);
    }

    @Test
    void withdrawingReviewReturnsProductToDraft() {
        Product product = publishableProduct();
        product.submitForReview(MERCHANT_ID, FIXED);
        product.pullEvents();

        product.withdrawReview(FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.DRAFT);
    }

    @Test
    void publishFromTakedownStateThrows() {
        Product product = publishableProduct();
        product.publish("admin-1", FIXED);
        product.emergencyTakedown("admin-1", "abuse", FIXED);
        product.pullEvents();

        assertThatThrownBy(() -> product.publish("admin-1", FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_INVALID_TRANSITION.getCode());
    }
    @Test
    void updateDescriptionTrimsAndClearsBlank() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        product.updateDescription("  hello  ", FIXED);
        assertThat(product.getDescription()).isEqualTo("hello");

        product.updateDescription("   ", FIXED);
        assertThat(product.getDescription()).isNull();
        assertThat(product.translations()).isEmpty();
    }

    @Test
    void updateTagsReplacesExistingTags() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        product.updateTags(List.of("sale", "new"), FIXED);

        assertThat(product.tags()).containsExactly("sale", "new");
    }

    @Test
    void updateMediaRejectsMoreThanTwelveItems() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        List<String> tooMany = java.util.stream.IntStream.range(0, 13)
                .mapToObj(index -> "https://cdn.example.com/" + index + ".jpg")
                .toList();

        assertThatThrownBy(() -> product.updateMedia(tooMany, FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void removeVariantRejectsLastVariantOfPublishedProduct() {
        Product product = publishableProduct();
        product.publish("admin-1", FIXED);

        assertThatThrownBy(() -> product.removeVariant("sku-1", FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_LAST_VARIANT.getCode());
    }
    @Test
    void softDeleteKeepsPreviousStatusAndRestoreReturnsIt() {
        Product product = publishableProduct();
        product.publish("admin-1", FIXED);

        product.softDelete(FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.DELETED);
        assertThat(product.getDeletedFromStatus()).isEqualTo(ProductStatus.PUBLISHED);
        assertThat(product.getDeletedAt()).isNotNull();

        product.restoreDeleted(FIXED);

        assertThat(product.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
        assertThat(product.getDeletedFromStatus()).isNull();
        assertThat(product.getDeletedAt()).isNull();
    }

    @Test
    void restoreDeletedRejectsProductsThatAreNotDeleted() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);

        assertThatThrownBy(() -> product.restoreDeleted(FIXED))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_INVALID_TRANSITION.getCode());
    }
}
