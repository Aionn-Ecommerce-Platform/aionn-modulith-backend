package com.aionn.catalog.domain.model;

import com.aionn.sharedkernel.domain.Guard;
import com.aionn.sharedkernel.domain.model.AggregateRoot;
import com.aionn.catalog.domain.event.ProductEvents;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Getter
public class Product extends AggregateRoot {

    private final String productId;
    private final String merchantId;
    private String name;
    private String brandId;
    private final List<String> categoryIds = new ArrayList<>();
    private final List<String> imageList = new ArrayList<>();
    private final List<String> tags = new ArrayList<>();
    private final List<String> collectionIds = new ArrayList<>();
    private final Map<String, String> attributes = new LinkedHashMap<>();
    private final List<ProductVariant> variants = new ArrayList<>();
    private String description;
    private ProductStatus status;
    private ProductStatus deletedFromStatus;
    private Instant deletedAt;
    private String slug;
    private final Instant createdAt;
    private Instant updatedAt;
    private final long version;
    private final List<Translation> translations = new ArrayList<>();

    public record Translation(String locale, String name, String description) {}

    public List<Translation> translations() {
        return List.copyOf(translations);
    }

    public Product(
            String productId,
            String merchantId,
            String name,
            String brandId,
            List<String> categoryIds,
            List<String> imageList,
            List<String> tags,
            List<String> collectionIds,
            Map<String, String> attributes,
            List<ProductVariant> variants,
            String description,
            ProductStatus status,
            Instant createdAt,
            Instant updatedAt,
            long version,
            List<Translation> translations,
            ProductStatus deletedFromStatus,
            Instant deletedAt) {
        this.productId = productId;
        this.merchantId = merchantId;
        this.name = name;
        this.brandId = brandId;
        if (categoryIds != null)
            this.categoryIds.addAll(categoryIds);
        if (imageList != null)
            this.imageList.addAll(imageList);
        if (tags != null)
            this.tags.addAll(tags);
        if (collectionIds != null)
            this.collectionIds.addAll(collectionIds);
        if (attributes != null)
            this.attributes.putAll(attributes);
        if (variants != null)
            this.variants.addAll(variants);
        this.description = description;
        this.status = status;
        this.slug = com.aionn.catalog.domain.util.ProductSlug.generate(name);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
        if (translations != null)
            this.translations.addAll(translations);
        this.deletedFromStatus = deletedFromStatus;
        this.deletedAt = deletedAt;
    }

    public static Product create(String productId, String merchantId, String name, Clock clock) {
        Guard.require(name != null && !name.isBlank(),
                () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT, "name must not be blank"));
        Instant now = clock.instant();
        Product product = new Product(productId, merchantId, name.trim(), null,
                List.of(), List.of(), List.of(), List.of(), Map.of(), List.of(),
                null, ProductStatus.DRAFT, now, now, 0L, List.of(), null, null);
        product.registerEvent(new ProductEvents.ProductCreated(productId, merchantId, name, now));
        return product;
    }

    /** Restores the persisted slug when rehydrating from storage. */
    public void attachSlug(String slug) {
        if (slug != null && !slug.isBlank()) {
            this.slug = slug;
        }
    }

    public void ensureOwnedBy(String merchantId) {
        Guard.require(this.merchantId.equals(merchantId),
                () -> new CatalogException(CatalogErrorCode.PRODUCT_FORBIDDEN));
    }

    public void defineVariant(String skuId, Map<String, String> attributeValues, Money price, Clock clock) {
        defineVariant(skuId, attributeValues, price, null, clock);
    }

    public void defineVariant(String skuId, Map<String, String> attributeValues, Money price,
            ProductVariant.ParcelDimensions parcel, Clock clock) {
        if (parcel != null) {
            Guard.require(parcel.hasWeight(),
                    () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                            "Variant parcel requires a positive shipping weight"));
            Guard.require(parcel.isBoxComplete(),
                    () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                            "Variant parcel dimensions must include all of length/width/height"));
        }
        Map<String, String> normalizedAttributes =
                attributeValues == null ? Map.of() : Map.copyOf(attributeValues);
        for (ProductVariant existing : variants) {
            Guard.require(!existing.skuId().equals(skuId),
                    () -> new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_DUPLICATE,
                            "Variant id already exists"));
            Guard.require(!existing.matches(normalizedAttributes),
                    () -> new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_DUPLICATE,
                            "Variant attribute combination already exists"));
        }
        variants.add(new ProductVariant(skuId, normalizedAttributes, price, null, parcel));
        touch(clock);
        registerEvent(new ProductEvents.ProductVariantDefined(productId, skuId, Map.copyOf(normalizedAttributes), updatedAt));
    }

    public void removeVariant(String skuId, Clock clock) {
        ProductVariant existing = findVariant(skuId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_NOT_FOUND));
        Guard.require(status != ProductStatus.PUBLISHED || variants.size() > 1,
                () -> new CatalogException(CatalogErrorCode.PRODUCT_LAST_VARIANT));
        variants.remove(existing);
        touch(clock);
        registerEvent(new ProductEvents.ProductVariantRemoved(productId, skuId, merchantId, updatedAt, updatedAt));
    }

    public void changeVariantPrice(String skuId, Money newPrice, Clock clock) {
        ProductVariant existing = findVariant(skuId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_NOT_FOUND));
        BigDecimal oldAmount = existing.price() == null ? null : existing.price().amount();
        existing.setPrice(newPrice);
        touch(clock);
        registerEvent(new ProductEvents.ProductVariantPriceChanged(
                productId, skuId, oldAmount, newPrice.amount(), newPrice.currency(), updatedAt));
    }

    public void changeVariantParcel(String skuId, ProductVariant.ParcelDimensions parcel, Clock clock) {
        ProductVariant existing = findVariant(skuId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.PRODUCT_VARIANT_NOT_FOUND));
        Guard.require(parcel != null && parcel.hasWeight(),
                () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                        "Variant parcel requires a positive shipping weight"));
        Guard.require(parcel.isBoxComplete(),
                () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                        "Variant parcel dimensions must include all of length/width/height"));
        existing.setParcel(parcel);
        touch(clock);
        registerEvent(new ProductEvents.ProductVariantParcelChanged(
                productId, skuId, parcel.weightGram(), parcel.lengthCm(), parcel.widthCm(),
                parcel.heightCm(), updatedAt));
    }

    public void updateMedia(List<String> images, Clock clock) {
        Guard.require(images == null || images.size() <= 12,
                () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT,
                        "A product cannot have more than 12 media items"));
        this.imageList.clear();
        if (images != null) {
            this.imageList.addAll(images);
        }
        touch(clock);
        registerEvent(new ProductEvents.ProductMediaUpdated(productId, List.copyOf(this.imageList), updatedAt));
    }

    public void categorize(List<String> categoryIds, Clock clock) {
        Guard.require(categoryIds != null && !categoryIds.isEmpty(),
                () -> new CatalogException(CatalogErrorCode.PRODUCT_CATEGORY_REQUIRED));
        this.categoryIds.clear();
        this.categoryIds.addAll(categoryIds);
        touch(clock);
        registerEvent(new ProductEvents.ProductCategorized(productId, List.copyOf(this.categoryIds), updatedAt));
    }

    public void assignBrand(String brandId, Clock clock) {
        Guard.require(brandId != null && !brandId.isBlank(),
                () -> new CatalogException(CatalogErrorCode.INVALID_ARGUMENT, "brandId must not be blank"));
        this.brandId = brandId;
        touch(clock);
        registerEvent(new ProductEvents.ProductBrandAssigned(productId, brandId, updatedAt));
    }

    public void publish(String adminId, Clock clock) {
        Guard.require(!variants.isEmpty(),
                () -> new CatalogException(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS,
                        "Cannot publish without at least one SKU"));
        Guard.require(!categoryIds.isEmpty(),
                () -> new CatalogException(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS,
                        "Cannot publish without a category"));
        for (ProductVariant variant : variants) {
            ProductVariant.ParcelDimensions parcel = variant.parcel();
            Guard.require(parcel != null && parcel.hasWeight(),
                    () -> new CatalogException(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS,
                            "Cannot publish: SKU " + variant.skuId() + " is missing its shipping weight"));
            Guard.require(parcel.isBoxComplete(),
                    () -> new CatalogException(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS,
                            "Cannot publish: SKU " + variant.skuId()
                                    + " has incomplete parcel dimensions (need all of length/width/height)"));
        }
        ensureTransitionAllowed(ProductStatus.PUBLISHED);
        this.status = ProductStatus.PUBLISHED;
        touch(clock);
        registerEvent(new ProductEvents.ProductPublished(productId, adminId, updatedAt, updatedAt));
    }

    public void submitForReview(String ownerId, Clock clock) {
        ensureTransitionAllowed(ProductStatus.PENDING_REVIEW);
        this.status = ProductStatus.PENDING_REVIEW;
        touch(clock);
        registerEvent(new ProductEvents.ProductSubmittedForReview(productId, ownerId, updatedAt));
    }

    public void withdrawReview(Clock clock) {
        ensureTransitionAllowed(ProductStatus.DRAFT);
        this.status = ProductStatus.DRAFT;
        touch(clock);
        registerEvent(new ProductEvents.ProductReviewWithdrawn(productId, merchantId, updatedAt));
    }

    public void reject(String adminId, String reasonCode, String feedback, Clock clock) {
        ensureTransitionAllowed(ProductStatus.REJECTED);
        this.status = ProductStatus.REJECTED;
        touch(clock);
        registerEvent(new ProductEvents.ProductRejected(productId, adminId, reasonCode, feedback, updatedAt));
    }

    public void deactivate(String reason, Clock clock) {
        ensureTransitionAllowed(ProductStatus.HIDDEN);
        this.status = ProductStatus.HIDDEN;
        touch(clock);
        registerEvent(new ProductEvents.ProductDeactivated(productId, merchantId, reason, updatedAt, updatedAt));
    }

    public void restore(Clock clock) {
        ensureTransitionAllowed(ProductStatus.PUBLISHED);
        this.status = ProductStatus.PUBLISHED;
        touch(clock);
        registerEvent(new ProductEvents.ProductRestored(productId, updatedAt, updatedAt));
    }

    public void emergencyTakedown(String adminId, String reason, Clock clock) {
        ensureTransitionAllowed(ProductStatus.TAKEN_DOWN);
        this.status = ProductStatus.TAKEN_DOWN;
        touch(clock);
        registerEvent(new ProductEvents.ProductEmergencyTakedown(productId, adminId, reason, updatedAt, updatedAt));
    }

    /**
     * Soft-deletes the product. The previous status is kept so a merchant can
     * restore the product exactly as it was.
     */
    public void softDelete(Clock clock) {
        ensureTransitionAllowed(ProductStatus.DELETED);
        this.deletedFromStatus = this.status;
        this.deletedAt = clock.instant();
        this.status = ProductStatus.DELETED;
        touch(clock);
        registerEvent(new ProductEvents.ProductDeleted(productId, merchantId,
                List.copyOf(variants.stream().map(ProductVariant::skuId).toList()), updatedAt, updatedAt));
    }

    public void restoreDeleted(Clock clock) {
        if (this.status != ProductStatus.DELETED) {
            throw new CatalogException(CatalogErrorCode.PRODUCT_INVALID_TRANSITION,
                    "Product is not deleted");
        }
        ProductStatus target = deletedFromStatus == null ? ProductStatus.HIDDEN : deletedFromStatus;
        this.status = target;
        this.deletedFromStatus = null;
        this.deletedAt = null;
        touch(clock);
        registerEvent(new ProductEvents.ProductRestored(productId, updatedAt, updatedAt));
    }

    public void updateDescription(String description, Clock clock) {
        this.description = description == null || description.isBlank() ? null : description.trim();
        touch(clock);
        registerEvent(new ProductEvents.ProductMetadataUpdated(productId, List.copyOf(this.tags), updatedAt));
    }

    public void updateTags(List<String> tags, Clock clock) {
        this.tags.clear();
        if (tags != null) {
            this.tags.addAll(tags);
        }
        touch(clock);
        registerEvent(new ProductEvents.ProductMetadataUpdated(productId, List.copyOf(this.tags), updatedAt));
    }

    public void defineAttributes(Map<String, String> attributes, Clock clock) {
        this.attributes.clear();
        if (attributes != null) {
            this.attributes.putAll(attributes);
        }
        touch(clock);
        registerEvent(new ProductEvents.ProductAttributesDefined(productId, Map.copyOf(this.attributes), updatedAt));
    }

    public Optional<ProductVariant> findVariant(String skuId) {
        return variants.stream().filter(v -> v.skuId().equals(skuId)).findFirst();
    }

    public List<ProductVariant> variants() {
        return Collections.unmodifiableList(variants);
    }

    public List<String> categoryIds() {
        return List.copyOf(categoryIds);
    }

    public List<String> imageList() {
        return List.copyOf(imageList);
    }

    public List<String> tags() {
        return List.copyOf(tags);
    }

    public List<String> collectionIds() {
        return List.copyOf(collectionIds);
    }

    public Map<String, String> attributes() {
        return Map.copyOf(attributes);
    }

    private void ensureTransitionAllowed(ProductStatus next) {
        Guard.require(status.canTransitionTo(next),
                () -> new CatalogException(CatalogErrorCode.PRODUCT_INVALID_TRANSITION,
                        "Cannot transition from " + status + " to " + next));
    }

    private void touch(Clock clock) {
        this.updatedAt = clock.instant();
    }

    @Override
    protected String aggregateId() {
        return productId;
    }
}
