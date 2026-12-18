package com.aionn.catalog.infrastructure.integration;

import com.aionn.catalog.domain.model.ProductVariant;

import com.aionn.catalog.infrastructure.integration.catalog.CatalogQueryAdapter;

import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.application.port.out.product.ProductPersistencePort;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.catalog.domain.model.Product;
import com.aionn.sharedkernel.domain.vo.Money;
import com.aionn.contracts.port.catalog.CatalogQueryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

@ExtendWith(MockitoExtension.class)
class CatalogQueryAdapterTest {

    private static final String PRODUCT_ID = "01HZPRD0000000000000000001";
    private static final String MERCHANT_ID = "01HZMER0000000000000000001";
    private static final String ADMIN_ID = "01HZADM0000000000000000001";
    private static final ProductVariant.ParcelDimensions TEST_PARCEL = new ProductVariant.ParcelDimensions(500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5));

    @Mock
    private ProductPersistencePort productPersistencePort;
    @Mock
    private MerchantPersistencePort merchantPersistencePort;
    @Mock
    private com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort productReviewPersistencePort;

    @InjectMocks
    private CatalogQueryAdapter adapter;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        Merchant merchant = Merchant.register(MERCHANT_ID, "owner-1", "Acme", FIXED);
        merchant.activate(ADMIN_ID, "test", FIXED);
        org.mockito.Mockito.lenient().when(merchantPersistencePort.findById(MERCHANT_ID))
                .thenReturn(Optional.of(merchant));
        org.mockito.Mockito.lenient().when(productReviewPersistencePort.getRatingStatsByProductIds(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(Map.of());
    }

    private Product publishedProduct() {
        Product product = Product.create(PRODUCT_ID, MERCHANT_ID, "Widget", FIXED);
        product.categorize(List.of("01HZCAT0000000000000000001"), FIXED);
        product.defineVariant("sku-1", Map.of("color", "red"), Money.of(new BigDecimal("100"), "VND"), TEST_PARCEL, FIXED);
        product.publish(ADMIN_ID, FIXED);
        product.pullEvents();
        return product;
    }

    @Test
    void searchReturnsViewsWithinPriceRange() {
        // Price bounds are pushed into the persistence query (cheapest-variant
        // window) so offset paging runs on an already-filtered set. The adapter
        // over-fetches limit+1 as the next-page signal.
        when(productPersistencePort.searchPublished("widget", new BigDecimal("50"), new BigDecimal("150"), 11, 0))
                .thenReturn(List.of(publishedProduct()));

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10,
                        new BigDecimal("50"), new BigDecimal("150")));

        assertThat(views).hasSize(1);
        assertThat(views.get(0).productId()).isEqualTo(PRODUCT_ID);
        assertThat(views.get(0).variants()).hasSize(1);
    }

    @Test
    void searchMapsRatingOnlyForProductsWithVisibleReviews() {
        Product rated = publishedProduct();
        Product unrated = Product.create("01HZPRD0000000000000000002", MERCHANT_ID, "Widget Two", FIXED);
        unrated.categorize(List.of("01HZCAT0000000000000000001"), FIXED);
        unrated.defineVariant("sku-2", Map.of("color", "blue"), Money.of(new BigDecimal("120"), "VND"),
                TEST_PARCEL, FIXED);
        unrated.publish(ADMIN_ID, FIXED);
        unrated.pullEvents();
        when(productPersistencePort.searchPublished(null, null, null, 11, 0))
                .thenReturn(List.of(rated, unrated));
        when(productReviewPersistencePort.getRatingStatsByProductIds(List.of(PRODUCT_ID, "01HZPRD0000000000000000002")))
                .thenReturn(Map.of(PRODUCT_ID,
                        new com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort.RatingStats(4.5, 12L)));

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria(null, 10, null, null));

        assertThat(views).hasSize(2);
        assertThat(views.get(0).rating()).isNotNull();
        assertThat(views.get(0).rating().average()).isEqualTo(4.5);
        assertThat(views.get(1).rating()).isNull();
    }

    @Test
    void lookupMapsAggregateRating() {
        when(productPersistencePort.findAllBySkuIds(List.of("sku-1"))).thenReturn(List.of(publishedProduct()));
        when(productReviewPersistencePort.getRatingStatsByProductIds(List.of(PRODUCT_ID)))
                .thenReturn(Map.of(PRODUCT_ID,
                        new com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort.RatingStats(4.0, 3L)));

        CatalogQueryPort.LookupResult result = adapter.lookupByProductOrSkuIds(List.of("sku-1"));

        assertThat(result.products()).hasSize(1);
        assertThat(result.products().get(0).rating()).isNotNull();
        assertThat(result.products().get(0).rating().count()).isEqualTo(3L);
    }

    @Test
    void mapsAggregateRatingFromVisibleReviews() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(publishedProduct()));
        when(productReviewPersistencePort.getRatingStatsByProductIds(List.of(PRODUCT_ID)))
                .thenReturn(Map.of(PRODUCT_ID,
                        new com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort.RatingStats(4.5, 12L)));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        assertThat(view.get().rating()).isNotNull();
        assertThat(view.get().rating().average()).isEqualTo(4.5);
        assertThat(view.get().rating().count()).isEqualTo(12L);
    }

    @Test
    void returnsProductsWithoutRatingWhenReviewLookupFails() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(publishedProduct()));
        when(productReviewPersistencePort.getRatingStatsByProductIds(List.of(PRODUCT_ID)))
                .thenThrow(new RuntimeException("review store unavailable"));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        assertThat(view.get().rating()).isNull();
        assertThat(view.get().variants()).hasSize(1);
    }

    @Test
    void ignoresRatingAggregateWithZeroReviews() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(publishedProduct()));
        when(productReviewPersistencePort.getRatingStatsByProductIds(List.of(PRODUCT_ID)))
                .thenReturn(Map.of(PRODUCT_ID,
                        new com.aionn.catalog.application.port.out.review.ProductReviewPersistencePort.RatingStats(0.0, 0L)));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        assertThat(view.get().rating()).isNull();
    }

    @Test
    void ignoresListPriceWhenOriginalPriceIsNotHigherThanSellingPrice() {
        Product product = publishedProduct();
        product.variants().get(0).setOriginalPrice(Money.of(new BigDecimal("100"), "VND"));
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        assertThat(view.get().variants().get(0).originalPrice()).isNull();
    }

    @Test
    void mapsDiscountedOriginalPriceAsListPrice() {
        Product product = publishedProduct();
        product.variants().get(0).setOriginalPrice(Money.of(new BigDecimal("150"), "VND"));
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        CatalogQueryPort.VariantView variant = view.get().variants().get(0);
        assertThat(variant.price()).isEqualByComparingTo("100");
        assertThat(variant.originalPrice()).isEqualByComparingTo("150");
    }

    @Test
    void searchExcludesProductsOutsidePriceRange() {
        // Exclusion is enforced by the SQL price predicate; an out-of-window query
        // returns nothing to map.
        when(productPersistencePort.searchPublished("widget", new BigDecimal("200"), new BigDecimal("300"), 11, 0))
                .thenReturn(List.of());

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10,
                        new BigDecimal("200"), new BigDecimal("300")));

        assertThat(views).isEmpty();
    }

    @Test
    void findByProductOrSkuIdResolvesByProductId() {
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(publishedProduct()));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId(PRODUCT_ID);

        assertThat(view).isPresent();
        assertThat(view.get().productId()).isEqualTo(PRODUCT_ID);
    }

    @Test
    void findByProductOrSkuIdFallsBackToSkuLookup() {
        when(productPersistencePort.findById("sku-1")).thenReturn(Optional.empty());
        when(productPersistencePort.findAllBySkuIds(List.of("sku-1"))).thenReturn(List.of(publishedProduct()));

        Optional<CatalogQueryPort.ProductView> view = adapter.findByProductOrSkuId("sku-1");

        assertThat(view).isPresent();
    }

    @Test
    void lookupReportsNotFoundIds() {
        when(productPersistencePort.findAllBySkuIds(List.of("sku-1", "missing")))
                .thenReturn(List.of(publishedProduct()));
        when(productPersistencePort.findById("missing")).thenReturn(Optional.empty());

        CatalogQueryPort.LookupResult result = adapter.lookupByProductOrSkuIds(List.of("sku-1", "missing"));

        assertThat(result.products()).hasSize(1);
        assertThat(result.notFound()).containsExactly("missing");
    }

    @Test
    void searchWithoutPriceBoundsReturnsAll() {
        when(productPersistencePort.searchPublished("widget", null, null, 11, 0))
                .thenReturn(List.of(publishedProduct()));

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10, null, null));

        assertThat(views).hasSize(1);
        assertThat(views.get(0).variants().get(0).displayName()).contains("(");
    }

    @Test
    void searchExcludesTakenDownProducts() {
        Product takenDown = publishedProduct();
        takenDown.emergencyTakedown(ADMIN_ID, "abuse", FIXED);
        takenDown.pullEvents();
        when(productPersistencePort.searchPublished("widget", null, null, 11, 0)).thenReturn(List.of(takenDown));

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10, null, null));

        assertThat(views).isEmpty();
    }

    @Test
    void lookupResolvesByProductIdWhenNotSku() {
        Product product = publishedProduct();
        when(productPersistencePort.findAllBySkuIds(List.of(PRODUCT_ID))).thenReturn(List.of());
        when(productPersistencePort.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

        CatalogQueryPort.LookupResult result = adapter.lookupByProductOrSkuIds(List.of(PRODUCT_ID));

        assertThat(result.products()).hasSize(1);
        assertThat(result.notFound()).isEmpty();
    }

    @Test
    void findByProductOrSkuIdReturnsEmptyWhenUnknown() {
        when(productPersistencePort.findById("nope")).thenReturn(Optional.empty());
        when(productPersistencePort.findAllBySkuIds(List.of("nope"))).thenReturn(List.of());

        assertThat(adapter.findByProductOrSkuId("nope")).isEmpty();
    }

    @Test
    void searchIncludesWhenPriceMinOnlySatisfied() {
        when(productPersistencePort.searchPublished("widget", new BigDecimal("50"), null, 11, 0))
                .thenReturn(List.of(publishedProduct()));

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10, new BigDecimal("50"), null));

        assertThat(views).hasSize(1);
    }

    @Test
    void searchExcludesWhenAboveMaxOnly() {
        // Above-max exclusion is now applied by the SQL predicate; the port returns
        // no product for the adapter to map.
        when(productPersistencePort.searchPublished("widget", null, new BigDecimal("80"), 11, 0))
                .thenReturn(List.of());

        List<CatalogQueryPort.ProductView> views = adapter.search(
                new CatalogQueryPort.SearchCriteria("widget", 10, null, new BigDecimal("80")));

        assertThat(views).isEmpty();
    }
}
