package com.aionn.inventory.adapter.rest.controller;

import com.aionn.inventory.adapter.rest.support.session.CurrentMerchantIdArgumentResolver;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.dto.warehouse.query.ListWarehousesByOwnerQuery;
import com.aionn.contracts.port.catalog.MerchantOwnershipVerifierPort;
import org.mockito.Mockito;

import com.aionn.inventory.adapter.rest.mapper.warehouse.WarehouseDtoMapper;

import org.mapstruct.factory.Mappers;

import com.aionn.inventory.adapter.rest.dto.warehouse.request.AdjustPriorityRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.AdminReasonRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.ChangeWarehouseStatusRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.CreateWarehouseRequest;
import com.aionn.inventory.adapter.rest.dto.warehouse.request.UpdateWarehouseAddressRequest;
import com.aionn.inventory.adapter.rest.exception.InventoryExceptionHandler;
import com.aionn.inventory.adapter.rest.support.MockSecurityInterceptor;
import com.aionn.inventory.adapter.rest.support.TestAuth;
import com.aionn.inventory.adapter.rest.support.session.CurrentAdminIdArgumentResolver;
import com.aionn.inventory.application.dto.warehouse.command.AdjustPriorityCommand;
import com.aionn.inventory.application.dto.warehouse.command.ChangeStatusCommand;
import com.aionn.inventory.application.dto.warehouse.command.CreateWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.command.SuspendWarehouseCommand;
import com.aionn.inventory.application.dto.warehouse.result.WarehouseResult;
import com.aionn.inventory.application.port.in.warehouse.*;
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
import java.util.List;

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
class WarehouseControllerWebTest {

    @Mock private CreateWarehouseInputPort createWarehouseInputPort;
    @Mock private UpdateWarehouseAddressInputPort updateWarehouseAddressInputPort;
    @Mock private ChangeWarehouseStatusInputPort changeWarehouseStatusInputPort;
    @Mock private AdjustWarehousePriorityInputPort adjustWarehousePriorityInputPort;
    @Mock private SuspendWarehouseInputPort suspendWarehouseInputPort;
    @Mock private LiftWarehouseSuspensionInputPort liftWarehouseSuspensionInputPort;
    @Mock private GetWarehouseInputPort getWarehouseInputPort;
    @Mock private ListWarehousesByOwnerInputPort listWarehousesByOwnerInputPort;
    @Mock private ListWarehousesByAdminInputPort listWarehousesByAdminInputPort;
    @Mock private GetWarehouseStatsInputPort getWarehouseStatsInputPort;
    @Mock private MerchantOwnershipVerifierPort merchantOwnershipVerifierPort;

    private MockMvc mockMvc;
    private final JsonMapper objectMapper = JacksonMapperFactory.create();

    @BeforeEach
    void setUp() {
        WarehouseController controller = new WarehouseController(
                createWarehouseInputPort,
                updateWarehouseAddressInputPort,
                changeWarehouseStatusInputPort,
                adjustWarehousePriorityInputPort,
                suspendWarehouseInputPort,
                liftWarehouseSuspensionInputPort,
                getWarehouseInputPort,
                listWarehousesByOwnerInputPort,
                listWarehousesByAdminInputPort,
                getWarehouseStatsInputPort,
                Mappers.getMapper(WarehouseDtoMapper.class)
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new InventoryExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .setCustomArgumentResolvers(new CurrentAdminIdArgumentResolver(),
                        new CurrentMerchantIdArgumentResolver(merchantOwnershipVerifierPort))
                .addInterceptors(new MockSecurityInterceptor())
                .build();
        Mockito.lenient().when(merchantOwnershipVerifierPort.isOwnedBy(any(), any())).thenReturn(true);
    }

    @Test
    void createReturnsCreatedWithWarehouseResult() throws Exception {
        when(createWarehouseInputPort.execute(any(CreateWarehouseCommand.class)))
                .thenReturn(sample("WH_1", "ACTIVE", 1));

        mockMvc.perform(post("/api/v1/inventory/warehouses")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWarehouseRequest("addr", "Kho Test", "0901234567",
                                        "79", "760", "26740", 1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.warehouseId").value("WH_1"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        verify(createWarehouseInputPort).execute(argThat(command -> "M_1".equals(command.merchantId())));
    }

    @Test
    void updateAddressReturnsOkWithWarehouseResult() throws Exception {
        when(updateWarehouseAddressInputPort.execute(any())).thenReturn(sample("WH_1", "ACTIVE", 1));

        mockMvc.perform(put("/api/v1/inventory/warehouses/WH_1/address")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateWarehouseAddressRequest("39 Nguyen Thi Thap", "Kho Test",
                                        "0901234567", "79", "778", "27487"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warehouseId").value("WH_1"));

        verify(updateWarehouseAddressInputPort).execute(any());
    }

    @Test
    void changeStatusReturnsOkWithUpdatedStatus() throws Exception {
        when(changeWarehouseStatusInputPort.execute(any(ChangeStatusCommand.class)))
                .thenReturn(sample("WH_1", "INACTIVE", 1));

        mockMvc.perform(put("/api/v1/inventory/warehouses/WH_1/status")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangeWarehouseStatusRequest("INACTIVE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));

        verify(changeWarehouseStatusInputPort).execute(any(ChangeStatusCommand.class));
    }

    @Test
    void adjustPriorityReturnsOkWithNewPriority() throws Exception {
        when(adjustWarehousePriorityInputPort.execute(any(AdjustPriorityCommand.class)))
                .thenReturn(sample("WH_1", "ACTIVE", 5));

        mockMvc.perform(put("/api/v1/inventory/warehouses/WH_1/priority")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdjustPriorityRequest(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.priorityLevel").value(5));

        verify(adjustWarehousePriorityInputPort).execute(any(AdjustPriorityCommand.class));
    }

    @Test
    void suspendReturnsOkWithSuspendedStatus() throws Exception {
        when(suspendWarehouseInputPort.execute(any(SuspendWarehouseCommand.class)))
                .thenReturn(sample("WH_1", "SUSPENDED", 1));

        mockMvc.perform(post("/api/v1/inventory/warehouses/WH_1/suspend")
                        .with(TestAuth.authAdmin("admin-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdminReasonRequest("fraud"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    }

    @Test
    void getReturnsNotFoundWhenWarehouseMissing() throws Exception {
        when(getWarehouseInputPort.execute("WH_X", "M_1"))
                .thenThrow(new InventoryException(InventoryErrorCode.WAREHOUSE_NOT_FOUND));

        mockMvc.perform(get("/api/v1/inventory/warehouses/WH_X")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void listMineReturnsCallerOwnedWarehouses() throws Exception {
        when(listWarehousesByOwnerInputPort.execute(
                new ListWarehousesByOwnerQuery("M_1", null, null, 0, 10)))
                .thenReturn(new PageResult<>(
                        List.of(sample("WH_1", "ACTIVE", 1), sample("WH_2", "ACTIVE", 2)),
                        0, 10, 2, 2));

        mockMvc.perform(get("/api/v1/inventory/warehouses")
                        .with(TestAuth.authUser("owner-1", "ROLE_MERCHANT"))
                        .header("X-Merchant-Id", "M_1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].warehouseId").value("WH_1"))
                .andExpect(jsonPath("$.data[1].warehouseId").value("WH_2"));
    }

    private WarehouseResult sample(String id, String status, int priority) {
        Instant now = Instant.now();
        return new WarehouseResult(id, "M_1", "addr", null, null, null, null, null, priority, status, now, now);
    }
}
