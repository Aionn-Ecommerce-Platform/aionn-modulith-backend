package com.aionn.shipping.adapter.rest.controller;

import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import com.aionn.shipping.adapter.rest.dto.address.request.ValidateAddressRequest;
import com.aionn.shipping.adapter.rest.exception.ShippingExceptionHandler;
import com.aionn.shipping.application.dto.address.result.ValidatedShippingAddressResult;
import com.aionn.shipping.application.port.in.address.ValidateShippingAddressInputPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ShippingAddressControllerWebTest {

    @Mock
    private ValidateShippingAddressInputPort validateShippingAddressInputPort;

    private MockMvc mockMvc;
    private final JsonMapper objectMapper = JacksonMapperFactory.create();

    @BeforeEach
    void setUp() {
        ShippingAddressController controller = new ShippingAddressController(validateShippingAddressInputPort);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ShippingExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    void validateReturnsResolvedAddress() throws Exception {
        when(validateShippingAddressInputPort.execute(any())).thenReturn(
                new ValidatedShippingAddressResult(
                        "Ho Chi Minh", "District 1", "Ben Nghe"));

        mockMvc.perform(post("/api/v1/shipping/address/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ValidateAddressRequest("79", "760", "26740"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.wardName").value("Ben Nghe"));
    }
}
