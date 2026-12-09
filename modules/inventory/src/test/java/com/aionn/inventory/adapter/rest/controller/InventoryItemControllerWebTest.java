package com.aionn.inventory.adapter.rest.controller;

import java.util.List;

import com.aionn.inventory.adapter.rest.mapper.inventory.InventoryItemDtoMapper;

import org.mapstruct.factory.Mappers;

import com.aionn.inventory.adapter.rest.dto.inventory.request.ConfigureSafetyStockRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.EmergencyLockRequest;
import com.aionn.inventory.adapter.rest.dto.inventory.request.InitializeStockRequest;
import com.aionn.inventory.adapter.rest.exception.InventoryExceptionHandler;
import com.aionn.inventory.adapter.rest.support.MockSecurityInterceptor;
import com.aionn.inventory.adapter.rest.support.TestAuth;
import com.aionn.inventory.adapter.rest.support.session.CurrentAdminIdArgumentResolver;
import com.aionn.inventory.application.dto.inventory.command.ConfigureSafetyStockCommand;
import com.aionn.inventory.application.dto.inventory.command.EmergencyLockCommand;
import com.aionn.inventory.application.dto.inventory.command.InitializeStockCommand;
import com.aionn.inventory.application.dto.inventory.result.InventoryItemResult;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.port.in.inventory.*;
import com.aionn.inventory.domain.exception.InventoryErrorCode;
import com.aionn.inventory.domain.exception.InventoryException;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InventoryItemControllerWebTest {

    @Mock private InitializeStockInputPort initializeStockInputPort;
    @Mock private ConfigureSafetyStockInputPort configureSafetyStockInputPort;
    @Mock private ManualAdjustmentInputPort manualAdjustmentInputPort;
    @Mock private EmergencyLockInputPort emergencyLockInputPort;
    @Mock private EmergencyUnlockInputPort emergencyUnlockInputPort;
    @Mock private AuditInventoryInputPort auditInventoryInputPort;
    @Mock private TrackBatchAndExpiryInputPort trackBatchAndExpiryInputPort;
    @Mock private ListInventoryItemsBySkuInputPort listInventoryItemsBySkuInputPort;
    @Mock private ListInventoryItemsByWarehouseInputPort listInventoryItemsByWarehouseInputPort;
    @Mock private GetInventoryWarehouseStatsInputPort getInventoryWarehouseStatsInputPort;
    @Mock private GetAdminInventoryStatsInputPort getAdminInventoryStatsInputPort;
    @Mock private GetInventoryItemInputPort getInventoryItemInputPort;
    @Mock private GetMerchantLowStockInputPort getMerchantLowStockInputPort;
    @Mock private ListAdminLowStockInputPort listAdminLowStockInputPort;
    @Mock private ListAdminInventoryInputPort listAdminInventoryInputPort;

    private MockMvc mockMvc;
    private final JsonMapper objectMapper = JacksonMapperFactory.create();

    @BeforeEach
    void setUp() {
        InventoryItemController controller = new InventoryItemController(
                initializeStockInputPort,
                configureSafetyStockInputPort,
                manualAdjustmentInputPort,
                emergencyLockInputPort,
                emergencyUnlockInputPort,
                auditInventoryInputPort,
                trackBatchAndExpiryInputPort,
                listInventoryItemsBySkuInputPort,
                listInventoryItemsByWarehouseInputPort,
                getInventoryWarehouseStatsInputPort,
                getAdminInventoryStatsInputPort,
                getInventoryItemInputPort,
                getMerchantLowStockInputPort,
                listAdminLowStockInputPort,
                listAdminInventoryInputPort,
                Mappers.getMapper(InventoryItemDtoMapper.class)
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new InventoryExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .setCustomArgumentResolvers(new CurrentAdminIdArgumentResolver())
                .addInterceptors(new MockSecurityInterceptor())
                .build();
    }

    @Test
    void initializeReturnsCreatedWithResult() throws Exception {
        InventoryItemResult result = sampleResult(10, 10);
        when(initializeStockInputPort.execute(any(InitializeStockCommand.class))).thenReturn(result);

        mockMvc.perform(post("/api/v1/inventory/items")
                        .with(TestAuth.authUser("user-1", "ROLE_MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new InitializeStockRequest("SKU_1", "WH_1", 10))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.skuId").value("SKU_1"))
                .andExpect(jsonPath("$.data.warehouseId").value("WH_1"))
                .andExpect(jsonPath("$.data.physicalQty").value(10));

        verify(initializeStockInputPort).execute(any(InitializeStockCommand.class));
    }

    @Test
    void getReturnsInventoryItem() throws Exception {
        when(getInventoryItemInputPort.execute("user-1", "SKU_1", "WH_1")).thenReturn(sampleResult(10, 7));

        mockMvc.perform(get("/api/v1/inventory/items/SKU_1/WH_1")
                        .with(TestAuth.authUser("user-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.availableQty").value(7));

        verify(getInventoryItemInputPort).execute("user-1", "SKU_1", "WH_1");
    }

    @Test
    void getReturnsNotFoundWhenItemMissing() throws Exception {
        when(getInventoryItemInputPort.execute("user-1", "SKU_X", "WH_1"))
                .thenThrow(new InventoryException(InventoryErrorCode.INVENTORY_ITEM_NOT_FOUND));

        mockMvc.perform(get("/api/v1/inventory/items/SKU_X/WH_1")
                        .with(TestAuth.authUser("user-1")))
                .andExpect(status().isNotFound());
    }

    @Test
    void configureSafetyStockReturnsOk() throws Exception {
        InventoryItemResult result = sampleResult(10, 10);
        when(configureSafetyStockInputPort.execute(any(ConfigureSafetyStockCommand.class))).thenReturn(result);

        mockMvc.perform(put("/api/v1/inventory/items/SKU_1/WH_1/safety-stock")
                        .with(TestAuth.authUser("user-1", "ROLE_MERCHANT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ConfigureSafetyStockRequest(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skuId").value("SKU_1"));

        verify(configureSafetyStockInputPort).execute(any(ConfigureSafetyStockCommand.class));
    }

    @Test
    void emergencyLockReturnsOk() throws Exception {
        InventoryItemResult result = sampleResult(10, 10);
        when(emergencyLockInputPort.execute(any(EmergencyLockCommand.class))).thenReturn(result);

        mockMvc.perform(post("/api/v1/inventory/items/SKU_1/WH_1/lock")
                        .with(TestAuth.authAdmin("admin-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EmergencyLockRequest("audit"))))
                .andExpect(status().isOk());

        verify(emergencyLockInputPort).execute(any(EmergencyLockCommand.class));
    }

    @Test
    void adminLowStockReturnsPaginatedInventory() throws Exception {
        when(listAdminLowStockInputPort.execute(any()))
                .thenReturn(new PageResult<>(List.of(sampleResult(10, 2)), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/inventory/items/admin/low-stock")
                        .with(TestAuth.authAdmin("admin-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].skuId").value("SKU_1"));
    }

    private InventoryItemResult sampleResult(int physical, int available) {
        Instant now = Instant.now();
        return new InventoryItemResult("SKU_1", "WH_1", physical, available,
                physical - available, 0, false, null, null, now, now);
    }
}
