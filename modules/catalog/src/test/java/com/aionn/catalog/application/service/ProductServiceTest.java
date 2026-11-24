package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.product.command.CloneProductCommand;
import com.aionn.catalog.application.dto.product.command.DefineAttributesCommand;
import com.aionn.catalog.application.dto.product.command.EmergencyTakedownCommand;
import com.aionn.catalog.application.dto.product.command.RejectProductCommand;
import com.aionn.catalog.application.dto.product.command.RemoveVariantCommand;
import com.aionn.catalog.application.dto.product.command.RestoreProductCommand;
import com.aionn.catalog.application.dto.product.command.SubmitForReviewCommand;
import com.aionn.catalog.application.dto.product.command.UpdateDescriptionCommand;
import com.aionn.catalog.application.dto.product.command.UpdateMediaCommand;
import com.aionn.catalog.application.dto.product.command.UpdateProductContentCommand;
import com.aionn.catalog.application.dto.search.ProductSearchCriteria;
import com.aionn.catalog.application.dto.search.ProductSearchDocument;
import com.aionn.catalog.application.dto.search.ProductSearchResult;
import com.aionn.catalog.application.mapper.ProductSearchDocumentMapper;
import com.aionn.catalog.application.port.out.attribute.AttributeTemplatePersistencePort;
import com.aionn.catalog.application.port.out.integration.CatalogIntegrationEventPublisherPort;
import com.aionn.contracts.port.inventory.InventoryReadinessPort;
import com.aionn.catalog.application.port.out.product.ProductSoldCounterPersistencePort;
import com.aionn.catalog.application.port.out.product.UserBrowsingHistoryPersistencePort;
import com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort;
import com.aionn.catalog.application.port.out.search.ProductSearchIndex;
import com.aionn.catalog.domain.model.ProductVariant;
import com.aionn.catalog.domain.model.UserBrowsingHistory;
import java.time.ZoneOffset;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import com.aionn.catalog.application.dto.common.PageResult;
import com.aionn.catalog.application.dto.product.command.AssignBrandCommand;
import com.aionn.catalog.application.dto.product.command.AssignCategoriesCommand;
import com.aionn.catalog.application.dto.product.command.BulkPriceUpdateCommand;
import com.aionn.catalog.application.dto.product.command.ChangeVariantPriceCommand;
import com.aionn.catalog.application.dto.product.command.CreateProductCommand;
import com.aionn.catalog.application.dto.product.command.DeactivateProductCommand;
import com.aionn.catalog.application.dto.product.command.DefineVariantCommand;
import com.aionn.catalog.application.dto.product.command.PublishProductCommand;
import com.aionn.catalog.application.dto.product.command.RecordSearchIntentCommand;
import com.aionn.catalog.application.dto.product.result.BulkPriceUpdateResult;
import com.aionn.catalog.application.dto.product.result.ProductResult;
import com.aionn.catalog.application.mapper.ProductResultMapper;
import com.aionn.catalog.application.policy.BulkPriceUpdatePolicy;
import com.aionn.catalog.application.policy.ProductClonePolicy;
import com.aionn.catalog.application.policy.SearchIndexBatchPolicy;
import com.aionn.catalog.application.port.out.brand.BrandPersistencePort;
import com.aionn.catalog.application.port.out.category.CategoryPersistencePort;
import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Brand;
import com.aionn.catalog.domain.model.Category;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.catalog.domain.model.Product;
import com.aionn.catalog.domain.valueobject.ProductStatus;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

        private static final String PRODUCT_ID = "01HZPRD0000000000000000001";
        private static final String MERCHANT_ID = "01HZMER0000000000000000001";
        private static final String BRAND_ID = "01HZBRD0000000000000000001";
        private static final String CATEGORY_ID = "01HZCAT0000000000000000001";
        private static final String ADMIN_ID = "01HZADM0000000000000000001";

        @Mock
        private ProductPersistencePort productPersistencePort;
        @Mock
        private UserBrowsingHistoryPersistencePort userBrowsingHistoryPersistencePort;
        @Mock
        private MerchantPersistencePort merchantPersistencePort;
        @Mock
        private BrandPersistencePort brandPersistencePort;
        @Mock
        private CategoryPersistencePort categoryPersistencePort;
        @Mock
        private TransactionTemplate transactionTemplate;
        @Mock
        private ProductSearchIndex catalogSearchIndex;
        @Mock
        private ProductSearchDocumentMapper searchDocumentMapper;
        @Mock
        private AttributeTemplatePersistencePort attributeTemplatePersistencePort;
        @Mock
        private ProductReviewPersistencePort productReviewPersistencePort;
        @Mock
        private ProductSoldCounterPersistencePort productSoldCounterPersistencePort;
        @Mock
        private ProductResultMapper productResultMapper;
        @Mock
        private BulkPriceUpdatePolicy bulkPriceUpdatePolicy;
        @Mock
        private ProductClonePolicy productClonePolicy;
        @Mock
        private SearchIndexBatchPolicy searchIndexBatchPolicy;
        @Mock
        private EventPublisher eventPublisher;
        @Mock
        private CatalogIntegrationEventPublisherPort integrationEventPublisher;
        @Mock
        private InventoryReadinessPort inventoryReadinessPort;

        @Spy
        private Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

        @InjectMocks
        private ProductService productService;

        private ProductResult sampleResult;

        @BeforeEach
        void setUp() {
                lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
                Merchant activeMerchant = Merchant.register(MERCHANT_ID, "owner-1", "Acme",
                                new BigDecimal("0.05"), FIXED);
                activeMerchant.activate(ADMIN_ID, "test", FIXED);
                lenient().when(merchantPersistencePort.findById(MERCHANT_ID))
                                .thenReturn(Optional.of(activeMerchant));
                lenient().when(productClonePolicy.nameSuffix()).thenReturn(" (Copy)");
                lenient().when(inventoryReadinessPort.findSkusWithoutInventory(any()))
                                .thenReturn(Set.of());
                sampleResult = new ProductResult(
                                PRODUCT_ID, MERCHANT_ID, "Widget", null,
                                List.of(), List.of(), List.of(), Map.of(),
                                List.of(), null, "DRAFT",
                                Instant.now(), Instant.now());
        }

        private static final ProductVariant.ParcelDimensions PARCEL =
                new ProductVariant.ParcelDimensions(
                        500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5));

        @Test
    void updateContentAppliesMediaDescriptionAndTags() {
        Product product = publishableProduct();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(productPersistencePort.save(ArgumentMatchers.any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.updateContent(new UpdateProductContentCommand(
                PRODUCT_ID, MERCHANT_ID, List.of("https://cdn.example.com/cover.jpg"),
                "  detailed description  ", List.of("new", "sale")));

        assertThat(result.imageList()).containsExactly("https://cdn.example.com/cover.jpg");
        assertThat(result.getDescription()).isEqualTo("detailed description");
        assertThat(result.tags()).containsExactly("new", "sale");
    }

    @Test
    void updateDescriptionStoresTrimmedValue() {
        Product product = publishableProduct();
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
        when(productPersistencePort.save(ArgumentMatchers.any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Product result = productService.updateDescription(
                new UpdateDescriptionCommand(PRODUCT_ID, MERCHANT_ID, "  short text  "));

        assertThat(result.getDescription()).isEqualTo("short text");
    }

    @Test
    void listByMerchantWithFiltersUsesSearchCounts() {
        OffsetPagination pagination = OffsetPagination.of(0, 20);
        Product product = publishableProduct();
        when(productPersistencePort.searchByMerchant(
                MERCHANT_ID, "widget", ProductStatus.DRAFT, List.of(CATEGORY_ID),
                BigDecimal.ONE, BigDecimal.TEN, "NEWEST", pagination))
                .thenReturn(List.of(product));
        when(productPersistencePort.countSearchByMerchant(
                MERCHANT_ID, "widget", ProductStatus.DRAFT, List.of(CATEGORY_ID),
                BigDecimal.ONE, BigDecimal.TEN))
                .thenReturn(1L);

        PageResult<Product> result = productService.listByMerchant(MERCHANT_ID, pagination,
                "widget", ProductStatus.DRAFT, List.of(CATEGORY_ID),
                BigDecimal.ONE, BigDecimal.TEN, "NEWEST");

        assertThat(result.content()).containsExactly(product);
        assertThat(result.totalElements()).isEqualTo(1L);
    }

    @Test
    void merchantStatsAggregatesCounters() {
        when(productPersistencePort.countByMerchantExcludingStatus(MERCHANT_ID, ProductStatus.DELETED))
                .thenReturn(5L);
        when(productPersistencePort.countByMerchantAndStatus(MERCHANT_ID, ProductStatus.PUBLISHED))
                .thenReturn(3L);
        when(productPersistencePort.countVariantsByMerchant(MERCHANT_ID)).thenReturn(9L);
        when(productPersistencePort.sumSoldCountByMerchant(MERCHANT_ID)).thenReturn(42L);

        ProductService.MerchantProductStats stats = productService.merchantStats(MERCHANT_ID);

        assertThat(stats.total()).isEqualTo(5L);
        assertThat(stats.published()).isEqualTo(3L);
        assertThat(stats.variants()).isEqualTo(9L);
        assertThat(stats.sold()).isEqualTo(42L);
    }

    private Product publishableProduct() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.categorize(List.of(CATEGORY_ID), FIXED);
                product.defineVariant("sku-1", Map.of("color", "red"),
                                Money.of(new BigDecimal("10.00"), "VND"), PARCEL, FIXED);
                product.pullEvents();
                return product;
        }

        @Test
        void createRequiresExistingMerchant() {
                when(merchantPersistencePort.findById("missing")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> productService.create(new CreateProductCommand("missing", "Widget")))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_NOT_FOUND.getCode());

                verify(productPersistencePort, never()).save(any());
        }

        @Test
        void createPersistsAndPublishes() {
                Merchant merchant = Merchant.register(MERCHANT_ID, "owner-1", "Acme", new BigDecimal("0.05"), FIXED);
                merchant.activate(ADMIN_ID, "test", FIXED);
                when(merchantPersistencePort.findById(MERCHANT_ID)).thenReturn(Optional.of(merchant));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                Product result = productService.create(new CreateProductCommand(MERCHANT_ID, "Widget"));

                assertThat(result.getName()).isEqualTo("Widget");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void defineVariantAddsSku() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.defineVariant(new DefineVariantCommand(PRODUCT_ID, MERCHANT_ID, "sku-1",
                                Map.of("color", "red"), new BigDecimal("10.00"), "VND",
                                500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5)));

                assertThat(product.variants()).hasSize(1);
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void defineVariantRejectsWhenNotOwner() {
                Product product = Product.create(PRODUCT_ID, "other-merchant", "Widget", FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

                assertThatThrownBy(() -> productService.defineVariant(new DefineVariantCommand(
                                PRODUCT_ID, MERCHANT_ID, "sku-1", Map.of("color", "red"),
                                new BigDecimal("10.00"), "VND",
                                500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5))))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_FORBIDDEN.getCode());
        }

        @Test
        void changeVariantPriceUpdatesSku() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.changeVariantPrice(new ChangeVariantPriceCommand(
                                PRODUCT_ID, MERCHANT_ID, "sku-1", new BigDecimal("20.00"), "VND"));

                assertThat(product.findVariant("sku-1").orElseThrow().price().amount())
                                .isEqualByComparingTo(new BigDecimal("20.00"));
        }

        @Test
        void bulkPriceUpdateRejectsOverBatchSize() {
                when(bulkPriceUpdatePolicy.maxUpdateSize()).thenReturn(2);
                List<BulkPriceUpdateCommand.Item> items = List.of(
                                new BulkPriceUpdateCommand.Item(PRODUCT_ID, "sku-1", new BigDecimal("1"), "VND"),
                                new BulkPriceUpdateCommand.Item(PRODUCT_ID, "sku-2", new BigDecimal("1"), "VND"),
                                new BulkPriceUpdateCommand.Item(PRODUCT_ID, "sku-3", new BigDecimal("1"), "VND"));

                assertThatThrownBy(() -> productService.bulkPriceUpdate(new BulkPriceUpdateCommand(MERCHANT_ID, items)))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_BULK_TOO_LARGE.getCode());
        }

        @Test
        void bulkPriceUpdateReturnsEmptyResultWhenNoItems() {
                BulkPriceUpdateResult result = productService.bulkPriceUpdate(
                                new BulkPriceUpdateCommand(MERCHANT_ID, List.of()));

                assertThat(result.updated()).isZero();
                assertThat(result.skipped()).isZero();
        }

        @Test
        void bulkPriceUpdateSkipsFailedItemsAndCountsSuccesses() {
                when(bulkPriceUpdatePolicy.maxUpdateSize()).thenReturn(10);
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.findById("missing")).thenReturn(Optional.empty());
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                List<BulkPriceUpdateCommand.Item> items = List.of(
                                new BulkPriceUpdateCommand.Item(PRODUCT_ID, "sku-1", new BigDecimal("20"), "VND"),
                                new BulkPriceUpdateCommand.Item("missing", "sku-2", new BigDecimal("30"), "VND"));

                BulkPriceUpdateResult result = productService.bulkPriceUpdate(
                                new BulkPriceUpdateCommand(MERCHANT_ID, items));

                assertThat(result.updated()).isEqualTo(1);
                assertThat(result.skipped()).isEqualTo(1);
                assertThat(result.failedSkus()).containsExactly("sku-2");
        }

        @Test
        void assignBrandRequiresActiveBrand() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                Brand brand = Brand.create(BRAND_ID, "Acme", null, null, FIXED);
                brand.softDelete("gone", FIXED);
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(brandPersistencePort.findById(BRAND_ID)).thenReturn(Optional.of(brand));

                assertThatThrownBy(() -> productService.assignBrand(
                                new AssignBrandCommand(PRODUCT_ID, MERCHANT_ID, BRAND_ID)))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_BRAND_NOT_APPROVED.getCode());
        }

        @Test
        void assignBrandSetsBrandIdWhenActive() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                Brand brand = Brand.create(BRAND_ID, "Acme", null, null, FIXED);
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(brandPersistencePort.findById(BRAND_ID)).thenReturn(Optional.of(brand));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.assignBrand(new AssignBrandCommand(PRODUCT_ID, MERCHANT_ID, BRAND_ID));

                assertThat(product.getBrandId()).isEqualTo(BRAND_ID);
        }

        @Test
        void categorizeRequiresAllCategoriesToExist() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(categoryPersistencePort.findById("missing")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> productService.categorize(new AssignCategoriesCommand(
                                PRODUCT_ID, MERCHANT_ID, List.of("missing"))))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.CATEGORY_NOT_FOUND.getCode());
        }

        @Test
        void categorizeRejectsEmptyList() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

                assertThatThrownBy(() -> productService.categorize(new AssignCategoriesCommand(
                                PRODUCT_ID, MERCHANT_ID, List.of())))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_CATEGORY_REQUIRED.getCode());
        }

        @Test
        void categorizeAppliesCategoriesWhenAllExist() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                product.pullEvents();
                Category category = Category.create(CATEGORY_ID, null, "A", "a", FIXED);
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(categoryPersistencePort.findById(CATEGORY_ID)).thenReturn(Optional.of(category));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.categorize(new AssignCategoriesCommand(
                                PRODUCT_ID, MERCHANT_ID, List.of(CATEGORY_ID)));

                assertThat(product.categoryIds()).containsExactly(CATEGORY_ID);
        }

        @Test
        void publishTransitionsAndPublishesDomainEvent() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.publish(new PublishProductCommand(PRODUCT_ID, MERCHANT_ID));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void publishRejectsVariantsWithoutInventoryRecord() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(inventoryReadinessPort.findSkusWithoutInventory(any()))
                                .thenReturn(Set.of("sku-1"));

                assertThatThrownBy(() -> productService.publish(
                                new PublishProductCommand(PRODUCT_ID, MERCHANT_ID)))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_PUBLISH_REQUIREMENTS.getCode());

                verify(productPersistencePort, never()).save(any());
        }

        @Test
        void deactivateHidesAndPublishesDomainEvent() {
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.deactivate(new DeactivateProductCommand(PRODUCT_ID, MERCHANT_ID, "policy"));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.HIDDEN);
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void getThrowsWhenProductMissing() {
                when(productPersistencePort.findById("missing")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> productService.get("missing"))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.PRODUCT_NOT_FOUND.getCode());
        }

        @Test
        void listByMerchantReturnsPageResult() {
                Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
                when(productPersistencePort.listByMerchant(MERCHANT_ID, OffsetPagination.of(0, 20)))
                                .thenReturn(List.of(product));
                when(productPersistencePort.countByMerchant(MERCHANT_ID)).thenReturn(1L);

                PageResult<Product> page = productService.listByMerchant(MERCHANT_ID, OffsetPagination.of(0, 20));

                assertThat(page.content()).hasSize(1);
                assertThat(page.content().get(0).getName()).isEqualTo("Widget");
                assertThat(page.totalElements()).isEqualTo(1L);
        }

        @Test
        void listByStatusReturnsPageResult() {
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                when(productPersistencePort.listByStatus(ProductStatus.PUBLISHED, OffsetPagination.of(0, 20)))
                                .thenReturn(List.of(product));
                when(productPersistencePort.countByStatus(ProductStatus.PUBLISHED)).thenReturn(1L);

                PageResult<Product> page = productService.listByStatus(ProductStatus.PUBLISHED,
                                OffsetPagination.of(0, 20));

                assertThat(page.content()).hasSize(1);
                assertThat(page.content().get(0).getStatus()).isEqualTo(ProductStatus.PUBLISHED);
        }

        @Test
        void removeVariantDelegatesToDomain() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.removeVariant(new RemoveVariantCommand(
                                PRODUCT_ID, MERCHANT_ID, "sku-1"));

                assertThat(product.variants()).isEmpty();
        }

        @Test
        void updateMediaReplacesImages() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.updateMedia(new UpdateMediaCommand(
                                PRODUCT_ID, MERCHANT_ID, List.of("img1", "img2")));

                assertThat(product.imageList()).containsExactly("img1", "img2");
        }

        @Test
        void emergencyTakedownPublishesDomainEvent() {
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.emergencyTakedown(
                                new EmergencyTakedownCommand(
                                                PRODUCT_ID, ADMIN_ID, "policy"));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.TAKEN_DOWN);
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void searchDelegatesToIndex() {
                var criteria = criteria("keyword", null, List.of(), List.of(), null, null);
                var hits = new ProductSearchIndex.SearchHits(
                                List.of(PRODUCT_ID), 1L, Map.of(), Map.of(), Map.of(), null, null);
                when(catalogSearchIndex.search(criteria)).thenReturn(Optional.of(hits));
                Product product = publishableProduct();
                when(productPersistencePort.findByIdsPreserveOrder(List.of(PRODUCT_ID))).thenReturn(List.of(product));

                PageResult<Product> page = productService.search("keyword", OffsetPagination.of(0, 20));

                assertThat(page.content()).hasSize(1);
                assertThat(page.content().get(0).getName()).isEqualTo("Widget");
                assertThat(page.totalElements()).isEqualTo(1L);
        }

        @Test
        void searchFallsBackToDatabaseWhenIndexUnavailable() {
                var criteria = criteria("nothing", null, List.of(), List.of(), null, null);
                when(catalogSearchIndex.search(criteria)).thenReturn(Optional.empty());
                when(productPersistencePort.searchPublished("nothing", 20, 0)).thenReturn(List.of());
                when(productPersistencePort.countSearchPublished("nothing")).thenReturn(0L);

                PageResult<Product> page = productService.search("nothing", OffsetPagination.of(0, 20));

                assertThat(page.content()).isEmpty();
        }

        @Test
        void getRelatedProductsUsesProductBrandAndCategories() {
                Product product = publishableProduct();
                product.assignBrand(BRAND_ID, FIXED);
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                Product related = Product.create("01HZPRD0000000000000000002", MERCHANT_ID, "Other", FIXED);
                when(productPersistencePort.findRelatedProducts(PRODUCT_ID, BRAND_ID, List.of(CATEGORY_ID), 5))
                                .thenReturn(List.of(related));

                List<Product> results = productService.getRelatedProducts(PRODUCT_ID, 5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Other");
        }

        @Test
        void getPopularProductsDelegatesToRepository() {
                Product product = publishableProduct();
                when(productPersistencePort.findPopularProducts(5)).thenReturn(List.of(product));

                List<Product> results = productService.getPopularProducts(5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Widget");
        }

        @Test
        void getPersonalizedProductsFallsBackToPopularWhenNoSignal() {
                Product popular = publishableProduct();
                when(productPersistencePort.findPopularProducts(5)).thenReturn(List.of(popular));

                List<Product> results = productService.getPersonalizedProducts(
                                "anonymousUser", List.of(), List.of(), 5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Widget");
                verify(productPersistencePort, never()).findPersonalizedProducts(anyList(), anyList(),
                                ArgumentMatchers.anyInt());
        }

        @Test
        void getPersonalizedProductsUsesBrowsingHistoryForRealUser() {
                UserBrowsingHistory history = new UserBrowsingHistory(
                                "user-1", List.of(CATEGORY_ID), List.of(BRAND_ID), List.of());
                when(userBrowsingHistoryPersistencePort.findByUserId("user-1")).thenReturn(Optional.of(history));
                Product product = publishableProduct();
                when(productPersistencePort.findPersonalizedProducts(List.of(CATEGORY_ID), List.of(BRAND_ID), 5))
                                .thenReturn(List.of(product));

                List<Product> results = productService.getPersonalizedProducts("user-1", null, null, 5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Widget");
        }

        @Test
        void getPersonalizedProductsFallsBackToPopularWhenNoMatches() {
                Product popular = publishableProduct();
                when(productPersistencePort.findPersonalizedProducts(List.of(CATEGORY_ID), List.of(), 5))
                                .thenReturn(List.of());
                when(productPersistencePort.findPopularProducts(5)).thenReturn(List.of(popular));

                List<Product> results = productService.getPersonalizedProducts(
                                null, List.of(CATEGORY_ID), List.of(), 5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Widget");
        }

        @Test
        void trackProductViewIgnoresAnonymousUser() {
                productService.trackProductView(PRODUCT_ID, "anonymousUser");

                verify(productPersistencePort, never()).findById(ArgumentMatchers.anyString());
                verify(userBrowsingHistoryPersistencePort, never()).save(any());
        }

        @Test
        void trackProductViewCreatesHistoryWhenAbsent() {
                Product product = publishableProduct();
                product.assignBrand(BRAND_ID, FIXED);
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(userBrowsingHistoryPersistencePort.findByUserId("user-1")).thenReturn(Optional.empty());

                productService.trackProductView(PRODUCT_ID, "user-1");

                verify(userBrowsingHistoryPersistencePort).save(any(
                                UserBrowsingHistory.class));
                verify(integrationEventPublisher).publishProductViewed(
                                PRODUCT_ID,
                                "user-1",
                                BRAND_ID,
                                List.of(CATEGORY_ID),
                                Instant.parse("2026-01-01T00:00:00Z"));
        }

        @Test
        void recordSearchIntentPublishesTrimmedKeywordAndFirstBrand() {
                productService.recordSearchIntent(new RecordSearchIntentCommand(
                                "user-1", "  widget  ", null, List.of("brand-1", "brand-2")));

                verify(integrationEventPublisher).publishSearchPerformed(
                                "user-1",
                                "widget",
                                List.of(),
                                "brand-1",
                                Instant.parse("2026-01-01T00:00:00Z"));
        }

        @Test
        void recordSearchIntentPublishesAFacetOnlyIntent() {
                productService.recordSearchIntent(new RecordSearchIntentCommand(
                                "user-1", " ", List.of(CATEGORY_ID), null));

                verify(integrationEventPublisher).publishSearchPerformed(
                                "user-1",
                                null,
                                List.of(CATEGORY_ID),
                                null,
                                Instant.parse("2026-01-01T00:00:00Z"));
        }

        @Test
        void recordSearchIntentSkipsAnonymousAndEmptyIntents() {
                productService.recordSearchIntent(new RecordSearchIntentCommand(
                                "anonymousUser", "widget", null, null));
                productService.recordSearchIntent(new RecordSearchIntentCommand(
                                " ", "widget", null, null));
                productService.recordSearchIntent(new RecordSearchIntentCommand(
                                "user-1", " ", List.of(), List.of()));

                verify(integrationEventPublisher, never()).publishSearchPerformed(
                                any(), any(), any(), any(), any());
        }

        @Test
        void searchCatalogMapsIndexHitsAndFacets() {
                ProductSearchCriteria criteria = new ProductSearchCriteria(
                                "widget", null, ProductStatus.PUBLISHED, List.of(), List.of(),
                                null, null, Map.of(),
                                ProductSearchCriteria.Sort.RELEVANCE, 0, 20);
                ProductSearchIndex.SearchHits hits = new ProductSearchIndex.SearchHits(
                                List.of(PRODUCT_ID), 1L, Map.of(BRAND_ID, 1L), Map.of(CATEGORY_ID, 1L),
                                Map.of(), new BigDecimal("10"), new BigDecimal("20"));
                when(catalogSearchIndex.search(criteria)).thenReturn(Optional.of(hits));
                Product product = publishableProduct();
                when(productPersistencePort.findByIdsPreserveOrder(List.of(PRODUCT_ID))).thenReturn(List.of(product));
                when(productResultMapper.toResult(product)).thenReturn(sampleResult);

                ProductSearchResult result = productService
                                .searchCatalog(criteria);

                assertThat(result.page().content()).containsExactly(sampleResult);
                assertThat(result.page().totalElements()).isEqualTo(1L);
                assertThat(result.facets().brands()).containsEntry(BRAND_ID, 1L);
                assertThat(result.facets().priceRange().min()).isEqualByComparingTo("10");
        }

        @Test
        void searchCatalogFallsBackToJpaWhenIndexUnavailable() {
                ProductSearchCriteria criteria = new ProductSearchCriteria(
                                "widget", null, ProductStatus.PUBLISHED, List.of(), List.of(),
                                null, null, Map.of(),
                                ProductSearchCriteria.Sort.RELEVANCE, 0, 20);
                when(catalogSearchIndex.search(criteria)).thenReturn(Optional.empty());
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                when(productPersistencePort.searchFallback(any(), eq(OffsetPagination.of(0, 20))))
                                .thenReturn(new ProductPersistencePort.FallbackPage(List.of(product), 1));
                when(productResultMapper.toResult(product)).thenReturn(sampleResult);

                ProductSearchResult result = productService
                                .searchCatalog(criteria);

                assertThat(result.page().content()).containsExactly(sampleResult);
                assertThat(result.facets().brands()).isEmpty();
        }

        private ProductSearchCriteria criteria(
                        String q, String merchantId, List<String> categoryIds,
                        List<String> brandIds,
                        BigDecimal min, BigDecimal max) {
                return new ProductSearchCriteria(
                                q, merchantId, ProductStatus.PUBLISHED, categoryIds, brandIds, min, max, Map.of(),
                                ProductSearchCriteria.Sort.RELEVANCE, 0, 20);
        }

        @Test
        void searchCatalogFallbackByMerchantAppliesFilters() {
                var c = criteria(null, MERCHANT_ID, List.of(CATEGORY_ID), List.of(BRAND_ID),
                                new BigDecimal("5"), new BigDecimal("50"));
                when(catalogSearchIndex.search(c)).thenReturn(Optional.empty());
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                product.assignBrand(BRAND_ID, FIXED);
                when(productPersistencePort.searchFallback(any(), eq(OffsetPagination.of(0, 20))))
                                .thenReturn(new ProductPersistencePort.FallbackPage(List.of(product), 1));
                when(productResultMapper.toResult(product)).thenReturn(sampleResult);

                var result = productService.searchCatalog(c);

                assertThat(result.page().content()).containsExactly(sampleResult);
        }

        @Test
        void searchCatalogFallbackNoTextUsesFindPublished() {
                var c = criteria(null, null, List.of(), List.of(), null, null);
                when(catalogSearchIndex.search(c)).thenReturn(Optional.empty());
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                when(productPersistencePort.searchFallback(any(), eq(OffsetPagination.of(0, 20))))
                                .thenReturn(new ProductPersistencePort.FallbackPage(List.of(product), 1));
                when(productResultMapper.toResult(product)).thenReturn(sampleResult);

                var result = productService.searchCatalog(c);

                assertThat(result.page().content()).containsExactly(sampleResult);
        }

        @Test
        void searchCatalogFallbackFiltersOutByBrandCategoryPrice() {
                var c = criteria(null, null, List.of("other-cat"), List.of("other-brand"), null, null);
                when(catalogSearchIndex.search(c)).thenReturn(Optional.empty());
                when(productPersistencePort.searchFallback(any(), eq(OffsetPagination.of(0, 20))))
                                .thenReturn(new ProductPersistencePort.FallbackPage(List.of(), 0));

                var result = productService.searchCatalog(c);

                assertThat(result.page().content()).isEmpty();
                assertThat(result.page().totalElements()).isZero();
        }

        @Test
        void searchCatalogHitsWithoutPriceBoundsHasNullPriceRange() {
                var c = criteria("widget", null, List.of(), List.of(), null, null);
                var hits = new ProductSearchIndex.SearchHits(
                                List.of(PRODUCT_ID), 1L, Map.of(), Map.of(), Map.of(), null, null);
                when(catalogSearchIndex.search(c)).thenReturn(Optional.of(hits));
                Product product = publishableProduct();
                when(productPersistencePort.findByIdsPreserveOrder(List.of(PRODUCT_ID))).thenReturn(List.of(product));
                when(productResultMapper.toResult(product)).thenReturn(sampleResult);

                var result = productService.searchCatalog(c);

                assertThat(result.facets().priceRange()).isNull();
        }

        @Test
        void getPersonalizedProductsUsesProvidedFiltersForAnonymousWithSignal() {
                Product product = publishableProduct();
                when(productPersistencePort.findPersonalizedProducts(List.of(CATEGORY_ID), List.of(), 5))
                                .thenReturn(List.of(product));

                List<Product> results = productService.getPersonalizedProducts(
                                "anonymousUser", List.of(CATEGORY_ID), List.of(), 5);

                assertThat(results).hasSize(1);
                assertThat(results.get(0).getName()).isEqualTo("Widget");
        }

        @Test
        void bulkPriceUpdateReturnsEmptyResultWhenItemsNull() {
                BulkPriceUpdateResult result = productService.bulkPriceUpdate(
                                new BulkPriceUpdateCommand(MERCHANT_ID, null));

                assertThat(result.updated()).isZero();
        }

        @Test
        void bulkPriceUpdateAppliesAllItems() {
                when(bulkPriceUpdatePolicy.maxUpdateSize()).thenReturn(10);
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                List<BulkPriceUpdateCommand.Item> items = List.of(
                                new BulkPriceUpdateCommand.Item(PRODUCT_ID, "sku-1", new BigDecimal("25"), "VND"));

                BulkPriceUpdateResult result = productService.bulkPriceUpdate(
                                new BulkPriceUpdateCommand(MERCHANT_ID, items));

                assertThat(result.updated()).isEqualTo(1);
                assertThat(result.skipped()).isZero();
                assertThat(product.findVariant("sku-1").orElseThrow().price().amount()).isEqualByComparingTo("25");
        }

        @Test
        void cloneCreatesNewProductForOwner() {
                Product source = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(source));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.clone(new CloneProductCommand(
                                PRODUCT_ID, MERCHANT_ID));

                verify(eventPublisher, Mockito.atLeastOnce()).publish(anyCollection());
        }

        @Test
        void submitForReviewTransitionsProduct() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.submitForReview(
                                new SubmitForReviewCommand(
                                                PRODUCT_ID, MERCHANT_ID));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.PENDING_REVIEW);
        }

        @Test
        void rejectTransitionsProduct() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.reject(new RejectProductCommand(
                                PRODUCT_ID, ADMIN_ID, "SPAM", "bad"));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.REJECTED);
        }

        @Test
        void restoreRepublishesHiddenProductAndPublishesDomainEvent() {
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                product.deactivate("policy", FIXED);
                product.pullEvents();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.restore(
                                new RestoreProductCommand(
                                                PRODUCT_ID, MERCHANT_ID));

                assertThat(product.getStatus()).isEqualTo(ProductStatus.PUBLISHED);
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void defineAttributesAppliesAttributes() {
                Product product = publishableProduct();
                when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));
                when(productPersistencePort.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

                productService.defineAttributes(
                                new DefineAttributesCommand(
                                                PRODUCT_ID, MERCHANT_ID, Map.of("color", "red")));

                assertThat(product.attributes()).containsEntry("color", "red");
        }

        @Test
        void getBySkuIdsMapsResults() {
                Product product = publishableProduct();
                when(productPersistencePort.findAllBySkuIds(List.of("sku-1"))).thenReturn(List.of(product));

                assertThat(productService.getBySkuIds(List.of("sku-1"))).containsExactly(product);
        }

        @Test
        void syncAllToSearchIndexPagesThroughPublishedProducts() {
                Product product = publishableProduct();
                product.publish(ADMIN_ID, FIXED);
                when(searchIndexBatchPolicy.batchSize()).thenReturn(100);
                when(productPersistencePort.findPublished(100, 0)).thenReturn(List.of(product));
                when(productPersistencePort.findPublished(100, 100)).thenReturn(List.of());
                ProductSearchDocument doc = new ProductSearchDocument(
                                PRODUCT_ID, MERCHANT_ID, "Widget", null, null, List.of(CATEGORY_ID),
                                List.of(), List.of(), List.of(), Map.of(), null, null, null, null, "PUBLISHED",
                                Instant.now(), 0.0, 0L, null);
                when(searchDocumentMapper.toSearchDocument(ArgumentMatchers.eq(product), any(), any(), anyDouble(),
                                anyLong()))
                                .thenReturn(doc);

                productService.syncAllToSearchIndex();

                verify(catalogSearchIndex).indexAll(List.of(doc));
        }
}
