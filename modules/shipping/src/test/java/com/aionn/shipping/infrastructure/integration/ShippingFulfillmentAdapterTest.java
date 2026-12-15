package com.aionn.shipping.infrastructure.integration;

import com.aionn.shipping.domain.model.Shipment;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;

import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import com.aionn.shipping.application.dto.shipment.command.CreateShipmentCommand;
import com.aionn.shipping.application.dto.shipment.command.QuoteShippingCommand;
import com.aionn.shipping.application.dto.shipment.result.ShipmentResult;
import com.aionn.shipping.application.port.in.shipment.RegisterShipmentInputPort;
import com.aionn.shipping.application.port.out.ShipmentPersistencePort;
import com.aionn.shipping.application.service.ReturnPickupService;
import com.aionn.shipping.application.service.ShipmentCarrierOrchestrator;
import com.aionn.shipping.application.service.ShipmentService;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.ordering.ReturnLookupPort;
import com.aionn.contracts.port.shipping.ShippingFulfillmentPort;
import com.aionn.contracts.port.inventory.WarehousePickupQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShippingFulfillmentAdapterTest {

        @Mock
        private ShipmentService shipmentService;

        @Mock
        private RegisterShipmentInputPort registerShipmentInputPort;

        @Mock
        private ShipmentCarrierOrchestrator shipmentCarrierOrchestrator;

        @Mock
        private ShipmentPersistencePort shipmentPersistencePort;

        @Mock
        private ReturnPickupService returnPickupService;

        @Mock
        private ReturnLookupPort returnLookupPort;

        @Mock
        private MerchantQueryPort merchantQueryPort;

        @Mock
        private WarehousePickupQueryPort warehousePickupQueryPort;

        private ShippingFulfillmentAdapter adapter;

        private static List<ShippingFulfillmentPort.Parcel> parcels() {
                return List.of(new ShippingFulfillmentPort.Parcel("sku-1",
                                500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5), 1));
        }

        @BeforeEach
        void setUp() {
                adapter = new ShippingFulfillmentAdapter(shipmentService, registerShipmentInputPort,
                                shipmentCarrierOrchestrator, shipmentPersistencePort, returnPickupService,
                                returnLookupPort, merchantQueryPort, warehousePickupQueryPort);
        }

        @Test
        void quoteCallsServiceAndReturnsResult() {
                ShippingQuoteResult quoteResult = new ShippingQuoteResult(
                                BigDecimal.valueOf(20000), "VND", "HN", "carrier", "desc", null, null);
                when(shipmentService.quote(any(QuoteShippingCommand.class))).thenReturn(quoteResult);

                var address = new ShippingFulfillmentPort.Address(
                                "John", "0912", "Addr", "W_1", "D_1", "P_1", "VN");

                var result = adapter.quote("O_1", "M_1", address, "VND", parcels(), null);

                assertThat(result.fee()).isEqualByComparingTo(BigDecimal.valueOf(20000));
                assertThat(result.currency()).isEqualTo("VND");
        }

        @Test
        void createAndRegisterCallsServiceAndReturnsResult() {
                Instant now = Instant.now();
                var addressVal = new ShipmentAddress(
                                "John", "0912", "Addr", "W_1", "D_1", "P_1", "VN");
                var dimensionsVal = new ShipmentDimensions(
                                500, BigDecimal.valueOf(15), BigDecimal.valueOf(10), BigDecimal.valueOf(5));
                Shipment createdShipment = Shipment
                                .request(
                                                "S_1", "O_1", "M_1", "U_1", addressVal, dimensionsVal,
                                                BigDecimal.ZERO, BigDecimal.valueOf(20000), "VND", FIXED);
                ShipmentResult registeredResult = new ShipmentResult(
                                "S_1", "O_1", "M_1", "U_1", "TR_1", "C_1", "L_1",
                                BigDecimal.ZERO, BigDecimal.valueOf(20000), "VND", "REGISTERED",
                                null, null, null, 0, null, null, null, null, null, null, null, null, null, now, now, "OUTBOUND", null);

                when(shipmentService.createShipmentsPerConsignment(any(CreateShipmentCommand.class)))
                                .thenReturn(List.of(createdShipment));
                when(registerShipmentInputPort.executeByMerchant("S_1", "M_1")).thenReturn(registeredResult);

                var address = new ShippingFulfillmentPort.Address(
                                "John", "0912", "Addr", "W_1", "D_1", "P_1", "VN");

                var result = adapter.createAndRegister(
                                "O_1", "M_1", "U_1", address, BigDecimal.ZERO, BigDecimal.valueOf(20000), "VND",
                                parcels());

                assertThat(result).hasSize(1);
                assertThat(result.get(0).shipmentId()).isEqualTo("S_1");
                assertThat(result.get(0).trackingCode()).isEqualTo("TR_1");
                assertThat(result.get(0).carrierOrderId()).isEqualTo("C_1");
                assertThat(result.get(0).labelUrl()).isEqualTo("L_1");
        }

        @Test
        void hasPickedUpShipmentDelegatesToService() {
                when(shipmentService.hasPickedUpShipment("O_1")).thenReturn(true);

                assertThat(adapter.hasPickedUpShipment("O_1")).isTrue();
        }

        @Test
        void cancelOpenShipmentsCancelsOnlyCancellableShipments() {
                Shipment cancellable = mock(Shipment.class);
                Shipment pickedUp = mock(Shipment.class);
                when(cancellable.isCancellable()).thenReturn(true);
                when(pickedUp.isCancellable()).thenReturn(false);
                when(cancellable.getShipmentId()).thenReturn("S_1");
                when(shipmentPersistencePort.findByOrderId("O_1"))
                                .thenReturn(List.of(cancellable, pickedUp));

                adapter.cancelOpenShipments("O_1", "user cancelled");

                verify(shipmentCarrierOrchestrator).cancelShipmentSystem("S_1", "user cancelled");
        }

        @Test
        void createReturnPickupResolvesMerchantOwnerAndDelegates() {
                ReturnLookupPort.ReturnSummary summary = new ReturnLookupPort.ReturnSummary(
                                "RET_1", "O_1", "U_1", "M_1", "APPROVED", "W_1");
                Shipment pickup = mock(Shipment.class);
                when(returnLookupPort.findReturn("RET_1")).thenReturn(java.util.Optional.of(summary));
                when(merchantQueryPort.findOwnerIdByMerchantId("M_1"))
                                .thenReturn(java.util.Optional.of("owner-1"));
                when(returnPickupService.createForReturn("RET_1", "owner-1")).thenReturn(pickup);
                when(pickup.getShipmentId()).thenReturn("S_RETURN");

                assertThat(adapter.createReturnPickup("RET_1")).isEqualTo("S_RETURN");
                verify(returnPickupService).createForReturn("RET_1", "owner-1");
        }
}
