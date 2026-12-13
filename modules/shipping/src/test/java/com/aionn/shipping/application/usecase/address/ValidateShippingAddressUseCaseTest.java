package com.aionn.shipping.application.usecase.address;

import com.aionn.shipping.application.dto.address.command.ValidateShippingAddressCommand;
import com.aionn.shipping.application.dto.address.result.ValidatedShippingAddressResult;
import com.aionn.shipping.application.port.out.ShippingAddressResolverPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ValidateShippingAddressUseCaseTest {

    @Mock
    ShippingAddressResolverPort addressResolverPort;

    @InjectMocks
    ValidateShippingAddressUseCase useCase;

    @Test
    void executeReturnsResolvedNames() {
        when(addressResolverPort.resolve("79", "760", "26740")).thenReturn(
                new ShippingAddressResolverPort.ResolvedAddress(
                        "Ho Chi Minh", "District 1", "Ben Nghe"));

        ValidatedShippingAddressResult result = useCase.execute(
                new ValidateShippingAddressCommand("79", "760", "26740"));

        assertThat(result.provinceName()).isEqualTo("Ho Chi Minh");
        assertThat(result.districtName()).isEqualTo("District 1");
        assertThat(result.wardName()).isEqualTo("Ben Nghe");
    }
}
