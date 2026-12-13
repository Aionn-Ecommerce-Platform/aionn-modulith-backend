package com.aionn.shipping.infrastructure.carrier;

import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GhnWarehouseAddressValidationAdapterTest {

    @Mock
    ShippingAddressResolverPort resolverPort;

    @InjectMocks
    GhnWarehouseAddressValidationAdapter adapter;

    @Test
    void validateReturnsEmptyWhenCarrierResolvesAddress() {
        when(resolverPort.resolve("79", "760", "26740")).thenReturn(
                new ShippingAddressResolverPort.ResolvedAddress(
                        "Ho Chi Minh", "District 1", "Ben Nghe"));

        assertThat(adapter.validate("79", "760", "26740")).isEmpty();
    }

    @Test
    void validateReturnsCarrierMessageWhenResolutionFails() {
        when(resolverPort.resolve("79", "760", "99999"))
                .thenThrow(new IllegalArgumentException("GHN has no matching ward"));

        assertThat(adapter.validate("79", "760", "99999"))
                .contains("GHN has no matching ward");
    }
}
