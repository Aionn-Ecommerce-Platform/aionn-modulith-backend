package com.aionn.catalog.adapter.rest.controller;

import com.aionn.catalog.adapter.rest.mapper.attribute.AttributeDtoMapper;

import org.mapstruct.factory.Mappers;

import com.aionn.catalog.adapter.rest.dto.attribute.request.ConfigureFilterableRequest;
import com.aionn.catalog.adapter.rest.dto.attribute.request.AddAttributeKeysRequest;
import com.aionn.catalog.adapter.rest.dto.attribute.request.CreateAttributeTemplateRequest;
import com.aionn.catalog.adapter.rest.exception.CatalogExceptionHandler;
import com.aionn.catalog.adapter.rest.support.MockSecurityInterceptor;
import com.aionn.catalog.adapter.rest.support.TestAuth;
import com.aionn.catalog.application.dto.attribute.command.ConfigureFilterableCommand;
import com.aionn.catalog.application.dto.attribute.command.AddAttributeKeysCommand;
import com.aionn.catalog.application.dto.attribute.command.CreateAttributeTemplateCommand;
import com.aionn.catalog.application.dto.attribute.query.GetAttributeTemplateByCategoryQuery;
import com.aionn.catalog.application.dto.attribute.query.GetAttributeTemplateQuery;
import com.aionn.catalog.application.dto.attribute.result.AttributeTemplateResult;
import com.aionn.catalog.application.port.in.attribute.ConfigureFilterableInputPort;
import com.aionn.catalog.application.port.in.attribute.AddAttributeKeysInputPort;
import com.aionn.catalog.application.port.in.attribute.CreateAttributeTemplateInputPort;
import com.aionn.catalog.application.port.in.attribute.GetAttributeTemplateByCategoryInputPort;
import com.aionn.catalog.application.port.in.attribute.UpdateAttributeTranslationsInputPort;
import com.aionn.catalog.application.port.in.attribute.GetAttributeTemplateInputPort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.platform.infrastructure.config.JacksonMapperFactory;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AttributeTemplateControllerWebTest {

    private static final String TEMPLATE_ID = "01HZTPL0000000000000000001";
    private static final String CATEGORY_ID = "01HZCAT0000000000000000001";

    @Mock
    private CreateAttributeTemplateInputPort createAttributeTemplateInputPort;
    @Mock
    private AddAttributeKeysInputPort addAttributeKeysInputPort;
    @Mock
    private ConfigureFilterableInputPort configureFilterableInputPort;
    @Mock
    private GetAttributeTemplateInputPort getAttributeTemplateInputPort;
    @Mock
    private GetAttributeTemplateByCategoryInputPort getAttributeTemplateByCategoryInputPort;
    @Mock
    private UpdateAttributeTranslationsInputPort updateAttributeTranslationsInputPort;

    private MockMvc mockMvc;
    private final JsonMapper objectMapper = JacksonMapperFactory.create();

    @BeforeEach
    void setUp() {
        AttributeTemplateController controller = new AttributeTemplateController(
                createAttributeTemplateInputPort,
                addAttributeKeysInputPort,
                configureFilterableInputPort,
                getAttributeTemplateInputPort,
                Mappers.getMapper(AttributeDtoMapper.class),
                getAttributeTemplateByCategoryInputPort,
                updateAttributeTranslationsInputPort);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new CatalogExceptionHandler())
                .addInterceptors(new MockSecurityInterceptor())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .build();
    }

    private AttributeTemplateResult sample() {
        return new AttributeTemplateResult(
                TEMPLATE_ID, CATEGORY_ID,
                Map.of("color", true, "size", true),
                Instant.now(), Instant.now());
    }

    @Test
    void createReturnsCreated() throws Exception {
        when(createAttributeTemplateInputPort.execute(any(CreateAttributeTemplateCommand.class)))
                .thenReturn(sample());

        mockMvc.perform(post("/api/v1/catalog/attribute-templates")
                .with(TestAuth.authUser("admin-1", "SYSTEM_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new CreateAttributeTemplateRequest(CATEGORY_ID, List.of("color", "size")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.templateId").value(TEMPLATE_ID));

        verify(createAttributeTemplateInputPort).execute(any(CreateAttributeTemplateCommand.class));
    }

    @Test
    void addAttributesReturnsUpdatedTemplate() throws Exception {
        when(addAttributeKeysInputPort.execute(any(AddAttributeKeysCommand.class)))
                .thenReturn(sample());

        mockMvc.perform(post("/api/v1/catalog/attribute-templates/" + TEMPLATE_ID + "/attributes")
                .with(TestAuth.authUser("admin-1", "SYSTEM_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new AddAttributeKeysRequest(List.of("material")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.templateId").value(TEMPLATE_ID));

        verify(addAttributeKeysInputPort).execute(any(AddAttributeKeysCommand.class));
    }

    @Test
    void configureFilterableReturnsOk() throws Exception {        when(configureFilterableInputPort.execute(any(ConfigureFilterableCommand.class)))
                .thenReturn(sample());

        mockMvc.perform(put("/api/v1/catalog/attribute-templates/" + TEMPLATE_ID + "/filterable")
                .with(TestAuth.authUser("admin-1", "SYSTEM_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ConfigureFilterableRequest("color", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.templateId").value(TEMPLATE_ID));

        verify(configureFilterableInputPort).execute(any(ConfigureFilterableCommand.class));
    }

    @Test
    void getReturnsTemplate() throws Exception {
        when(getAttributeTemplateInputPort.execute(any(GetAttributeTemplateQuery.class))).thenReturn(sample());

        mockMvc.perform(get("/api/v1/catalog/attribute-templates/" + TEMPLATE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.templateId").value(TEMPLATE_ID));
    }

    @Test
    void getReturnsNotFoundWhenServiceThrows() throws Exception {
        when(getAttributeTemplateInputPort.execute(any(GetAttributeTemplateQuery.class)))
                .thenThrow(new CatalogException(CatalogErrorCode.ATTRIBUTE_TEMPLATE_NOT_FOUND));

        mockMvc.perform(get("/api/v1/catalog/attribute-templates/missing"))
                .andExpect(status().isNotFound());

        verify(getAttributeTemplateInputPort).execute(argThat(q -> "missing".equals(q.templateId())));
    }

    @Test
    void getByCategoryReturnsTemplate() throws Exception {
        when(getAttributeTemplateByCategoryInputPort.execute(any(GetAttributeTemplateByCategoryQuery.class)))
                .thenReturn(sample());

        mockMvc.perform(get("/api/v1/catalog/attribute-templates").param("categoryId", CATEGORY_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryId").value(CATEGORY_ID));

        verify(getAttributeTemplateByCategoryInputPort)
                .execute(argThat(q -> CATEGORY_ID.equals(q.categoryId())));
    }
}
