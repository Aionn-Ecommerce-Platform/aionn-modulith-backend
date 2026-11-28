package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.product.command.DeleteProductCommand;
import com.aionn.catalog.application.dto.product.command.UndeleteProductCommand;
import com.aionn.catalog.application.port.out.merchant.WishlistPersistencePort;
import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Product;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import com.aionn.sharedkernel.application.port.EventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * Owns the irreversible-looking "delete" action. Products are soft-deleted so
 * order history, reviews and analytics stay intact; the previous status is
 * kept so the merchant can restore the product later.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductDeletionService {

    private final ProductPersistencePort productPersistencePort;
    private final OrderQueryPort orderQueryPort;
    private final FlashSaleQueryPort flashSaleQueryPort;
    private final WishlistPersistencePort wishlistPersistencePort;
    private final CartOperationsPort cartOperationsPort;
    private final EventPublisher eventPublisher;
    private final Clock clock;

    @Transactional
    public Product delete(DeleteProductCommand command) {
        Product product = ownedBy(command.productId(), command.merchantId());
        List<String> skuIds = product.variants().stream()
                .map(variant -> variant.skuId())
                .toList();
        if (orderQueryPort.hasOpenOrdersForSkus(skuIds)) {
            throw new CatalogException(CatalogErrorCode.PRODUCT_HAS_OPEN_ORDERS);
        }
        var activeFlashSales = flashSaleQueryPort.findActiveByProductIds(List.of(product.getProductId()));
        if (activeFlashSales != null && !activeFlashSales.isEmpty()) {
            throw new CatalogException(CatalogErrorCode.PRODUCT_IN_FLASH_SALE);
        }
        product.softDelete(clock);
        Product saved = productPersistencePort.save(product);
        eventPublisher.publish(product.pullEvents());
        cleanupReferences(product.getProductId(), skuIds);
        return saved;
    }

    @Transactional
    public Product undelete(UndeleteProductCommand command) {
        Product product = ownedBy(command.productId(), command.merchantId());
        product.restoreDeleted(clock);
        Product saved = productPersistencePort.save(product);
        eventPublisher.publish(product.pullEvents());
        return saved;
    }

    private void cleanupReferences(String productId, List<String> skuIds) {
        try {
            wishlistPersistencePort.removeByProduct(productId);
        } catch (RuntimeException ex) {
            log.warn("Unable to clear deleted product {} from wishlists", productId, ex);
        }
        try {
            cartOperationsPort.removeSkuFromCarts(skuIds);
        } catch (RuntimeException ex) {
            log.warn("Unable to clear deleted product {} SKUs from carts", productId, ex);
        }
    }

    private Product ownedBy(String productId, String merchantId) {
        Product product = productPersistencePort.findById(productId)
                .orElseThrow(() -> new CatalogException(CatalogErrorCode.PRODUCT_NOT_FOUND));
        product.ensureOwnedBy(merchantId);
        return product;
    }
}
