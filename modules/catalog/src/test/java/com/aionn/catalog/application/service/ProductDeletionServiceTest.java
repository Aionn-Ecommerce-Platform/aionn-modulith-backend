package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.product.command.DeleteProductCommand;
import com.aionn.catalog.application.dto.product.command.UndeleteProductCommand;
import com.aionn.catalog.application.port.out.merchant.WishlistPersistencePort;
import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Product;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.contracts.port.ordering.CartOperationsPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.contracts.port.promotion.FlashSaleQueryPort;
import com.aionn.sharedkernel.application.port.EventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductDeletionServiceTest {

    private static final String PRODUCT_ID = "01HZPRD0000000000000000001";
    private static final String MERCHANT_ID = "01HZMER0000000000000000001";

    @Mock
    private ProductPersistencePort productPersistencePort;
    @Mock
    private OrderQueryPort orderQueryPort;
    @Mock
    private FlashSaleQueryPort flashSaleQueryPort;
    @Mock
    private WishlistPersistencePort wishlistPersistencePort;
    @Mock
    private CartOperationsPort cartOperationsPort;
    @Mock
    private EventPublisher eventPublisher;

    private Clock clock;
    private ProductDeletionService service;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-23T00:00:00Z"), ZoneOffset.UTC);
        service = new ProductDeletionService(productPersistencePort, orderQueryPort,
                flashSaleQueryPort, wishlistPersistencePort, cartOperationsPort,
                eventPublisher, clock);
    }

    private Product product() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", clock);
        product.pullEvents();
        return product;
    }

    @Test
    void deleteSoftDeletesAndCleansReferences() {
        Product product = product();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(productPersistencePort.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = service.delete(new DeleteProductCommand(PRODUCT_ID, MERCHANT_ID));

        assertThat(result.getStatus()).isEqualTo(ProductStatus.DELETED);
        assertThat(result.getDeletedFromStatus()).isEqualTo(ProductStatus.DRAFT);
        verify(wishlistPersistencePort).removeByProduct(PRODUCT_ID);
        verify(cartOperationsPort).removeSkuFromCarts(anyCollection());
        verify(eventPublisher).publish(anyCollection());
    }

    @Test
    void deleteRejectsProductsWithOpenOrders() {
        Product product = product();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(orderQueryPort.hasOpenOrdersForSkus(any())).thenReturn(true);

        assertThatThrownBy(() -> service.delete(new DeleteProductCommand(PRODUCT_ID, MERCHANT_ID)))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_HAS_OPEN_ORDERS.getCode());
    }

    @Test
    void deleteRejectsProductsInActiveFlashSale() {
        Product product = product();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(flashSaleQueryPort.findActiveByProductIds(List.of(PRODUCT_ID)))
                .thenReturn(Map.of(PRODUCT_ID, new FlashSaleQueryPort.ProductFlashSale(
                        PRODUCT_ID, "campaign-1", Instant.now(), List.of())));

        assertThatThrownBy(() -> service.delete(new DeleteProductCommand(PRODUCT_ID, MERCHANT_ID)))
                .isInstanceOf(CatalogException.class)
                .extracting("errorCode")
                .isEqualTo(CatalogErrorCode.PRODUCT_IN_FLASH_SALE.getCode());
    }

    @Test
    void undeleteRestoresPreviousStatus() {
        Product product = product();
        product.softDelete(clock);
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(productPersistencePort.save(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = service.undelete(new UndeleteProductCommand(PRODUCT_ID, MERCHANT_ID));

        assertThat(result.getStatus()).isEqualTo(ProductStatus.DRAFT);
        assertThat(result.getDeletedFromStatus()).isNull();
    }
}
