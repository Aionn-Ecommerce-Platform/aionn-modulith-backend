package com.aionn.shipping.infrastructure.carrier;

import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GhnShippingAddressResolverAdapterTest {

    @Mock
    GhnAddressResolver resolver;

    @InjectMocks
    GhnShippingAddressResolverAdapter adapter;

    @Test
    void resolveReturnsLegacyCatalogueNames() {
        when(resolver.resolve(any(ShipmentAddress.class))).thenReturn(
                new GhnAddressResolver.ResolvedGhn(1, 2, "26740",
                        "Ho Chi Minh", "District 1", "Ben Nghe"));

        var result = adapter.resolve("79", "760", "26740");

        assertThat(result.provinceName()).isEqualTo("Ho Chi Minh");
        assertThat(result.districtName()).isEqualTo("District 1");
        assertThat(result.wardName()).isEqualTo("Ben Nghe");
    }
}
