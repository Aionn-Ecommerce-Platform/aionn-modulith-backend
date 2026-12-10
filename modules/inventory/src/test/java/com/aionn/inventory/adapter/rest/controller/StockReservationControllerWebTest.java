package com.aionn.inventory.adapter.rest.controller;

import com.aionn.inventory.adapter.rest.mapper.reservation.StockReservationDtoMapper;

import org.mapstruct.factory.Mappers;

import com.aionn.inventory.adapter.rest.dto.reservation.request.ReleaseReservationRequest;
import com.aionn.inventory.adapter.rest.dto.reservation.request.ReserveStockRequest;
import com.aionn.inventory.adapter.rest.exception.InventoryExceptionHandler;
import com.aionn.inventory.application.dto.reservation.command.CommitReservationCommand;
import com.aionn.inventory.application.dto.reservation.command.ReleaseReservationCommand;
import com.aionn.inventory.application.dto.reservation.command.ReserveStockCommand;
import com.aionn.inventory.application.dto.reservation.result.ReservationResult;
import com.aionn.inventory.application.dto.common.PageResult;
import com.aionn.inventory.application.port.in.reservation.CommitReservationInputPort;
import com.aionn.inventory.application.port.in.reservation.GetReservationInputPort;
import com.aionn.inventory.application.port.in.reservation.ListReservationsInputPort;
import com.aionn.inventory.application.port.in.reservation.ReleaseReservationInputPort;
import com.aionn.inventory.application.port.in.reservation.ReserveStockInputPort;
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

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class StockReservationControllerWebTest {

    @Mock private ReserveStockInputPort reserveStockInputPort;
    @Mock private CommitReservationInputPort commitReservationInputPort;
    @Mock private ReleaseReservationInputPort releaseReservationInputPort;
    @Mock private GetReservationInputPort getReservationInputPort;
    @Mock private ListReservationsInputPort listReservationsInputPort;

    private MockMvc mockMvc;
    private final JsonMapper objectMapper = JacksonMapperFactory.create();

    @BeforeEach
    void setUp() {
        StockReservationController controller = new StockReservationController(
                reserveStockInputPort,
                commitReservationInputPort,
                releaseReservationInputPort,
                getReservationInputPort,
                listReservationsInputPort,
                Mappers.getMapper(StockReservationDtoMapper.class)
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new InventoryExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    void reserveReturnsCreatedWithReservationId() throws Exception {
        ReservationResult result = sampleResult("R_1", "RESERVED");
        when(reserveStockInputPort.execute(any(ReserveStockCommand.class))).thenReturn(result);

        mockMvc.perform(post("/api/v1/inventory/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReserveStockRequest("SKU_1", "WH_1", "ORDER_1", 5, 60))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reservationId").value("R_1"))
                .andExpect(jsonPath("$.data.status").value("RESERVED"));

        verify(reserveStockInputPort).execute(any(ReserveStockCommand.class));
    }

    @Test
    void commitReturnsOkWithCommittedStatus() throws Exception {
        when(commitReservationInputPort.execute(any(CommitReservationCommand.class)))
                .thenReturn(sampleResult("R_1", "COMMITTED"));

        mockMvc.perform(post("/api/v1/inventory/reservations/R_1/commit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMMITTED"));

        verify(commitReservationInputPort).execute(any(CommitReservationCommand.class));
    }

    @Test
    void releaseReturnsOkWithReleasedStatus() throws Exception {
        when(releaseReservationInputPort.execute(any(ReleaseReservationCommand.class)))
                .thenReturn(sampleResult("R_1", "RELEASED"));

        mockMvc.perform(post("/api/v1/inventory/reservations/R_1/release")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReleaseReservationRequest("cancel"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RELEASED"));

        verify(releaseReservationInputPort).execute(any(ReleaseReservationCommand.class));
    }

    @Test
    void listReturnsPagedReservations() throws Exception {
        when(listReservationsInputPort.execute(any(), any(), any()))
                .thenReturn(new PageResult<>(
                        List.of(sampleResult("R_1", "RESERVED")), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/inventory/reservations")
                .param("page", "0")
                .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservationId").value("R_1"))
                .andExpect(jsonPath("$.paging.totalElements").value(1));

        verify(listReservationsInputPort).execute(any(), any(), any());
    }

    @Test
    void getReturnsReservationByIdWhenFound() throws Exception {
        when(getReservationInputPort.execute("R_1")).thenReturn(sampleResult("R_1", "RESERVED"));

        mockMvc.perform(get("/api/v1/inventory/reservations/R_1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationId").value("R_1"));
    }

    @Test
    void getReturnsNotFoundWhenReservationMissing() throws Exception {
        when(getReservationInputPort.execute("R_X"))
                .thenThrow(new InventoryException(InventoryErrorCode.STOCK_RESERVATION_NOT_FOUND));

        mockMvc.perform(get("/api/v1/inventory/reservations/R_X"))
                .andExpect(status().isNotFound());
    }

    private ReservationResult sampleResult(String id, String status) {
        Instant now = Instant.now();
        return new ReservationResult(id, "SKU_1", "WH_1", "ORDER_1", 5, status, now,
                now.plus(Duration.ofMinutes(15)), null);
    }
}
