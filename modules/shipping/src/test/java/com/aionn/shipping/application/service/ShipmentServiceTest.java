package com.aionn.shipping.application.service;

import com.aionn.shipping.domain.valueobject.ShipmentStatus;
import java.time.Clock;
import org.mockito.Mockito;

import com.aionn.shipping.application.dto.rate.result.ShippingQuoteResult;
import com.aionn.shipping.application.dto.shipment.command.*;
import com.aionn.shipping.application.policy.CarrierWebhookSecurityPolicy;
import com.aionn.shipping.application.policy.ShippingDefaultsPolicy;
import com.aionn.shipping.application.port.out.CarrierClient;
import com.aionn.shipping.application.port.out.CarrierWebhookIdempotencyPort;
import com.aionn.shipping.application.port.out.ShipmentPersistencePort;
import com.aionn.shipping.application.port.out.ShipmentEventPersistencePort;
import com.aionn.shipping.application.port.out.ShipmentItemPersistencePort;
import com.aionn.shipping.application.port.out.ShippingRatePersistencePort;
import com.aionn.shipping.application.port.out.integration.ShippingIntegrationEventPublisherPort;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import com.aionn.shipping.domain.model.Shipment;
import com.aionn.shipping.domain.model.ShippingRate;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;
import com.aionn.shipping.domain.valueobject.ShipmentTrackingEvent;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.contracts.port.catalog.MerchantQueryPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceTest {

        @Mock
        ShipmentPersistencePort shipmentRepository;
        @Mock
        ShipmentEventPersistencePort shipmentEventRepository;
        @Mock
        ShipmentItemPersistencePort shipmentItemRepository;
        @Mock
        ShippingRatePersistencePort rateRepository;
        @Mock
        EventPublisher eventPublisher;
        @Mock
        CarrierClient carrierClient;
        @Mock
        ShippingIntegrationEventPublisherPort integrationEventPublisher;
        @Mock
        MerchantQueryPort merchantQueryPort;
        @Mock
        OrderQueryPort orderQueryPort;
        @Mock
        ShippingDefaultsPolicy defaultsPolicy;
        @Mock
        CarrierWebhookSecurityPolicy webhookSecurityPolicy;
        @Mock
        CarrierWebhookIdempotencyPort webhookIdempotencyPort;
        @Mock
        TransactionTemplate transactionTemplate;

        ShipmentService service;

        private static final ShipmentAddress ADDRESS = new ShipmentAddress(
                        "John Doe", "0912345678", "123 Main", "00001", "001", "HN", "VN");
        private static final ShipmentDimensions DIMENSIONS = new ShipmentDimensions(
                        500, BigDecimal.valueOf(20), BigDecimal.valueOf(15), BigDecimal.valueOf(10));
        private static final List<QuoteShippingCommand.Parcel> PARCELS = List.of(
                        new QuoteShippingCommand.Parcel("sku-1", 500, BigDecimal.valueOf(20), BigDecimal.valueOf(15),
                                        BigDecimal.valueOf(10), 1));

        @BeforeEach
        void setUp() {
                lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
                lenient().when(webhookSecurityPolicy.isAuthorized(any())).thenReturn(true);
                lenient().when(webhookSecurityPolicy.isAuthorized(isNull())).thenReturn(true);
                lenient().when(webhookIdempotencyPort.claim(any())).thenReturn(true);
                lenient().when(defaultsPolicy.defaultCurrency()).thenReturn("VND");
                lenient().when(orderQueryPort.findOrderSummary(anyString()))
                                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                                                "ORDER_1", "U_1", "M_1",
                                                BigDecimal.valueOf(30000), "VND")));
                service = new ShipmentService(shipmentRepository, shipmentEventRepository, shipmentItemRepository,
                                rateRepository, eventPublisher,
                                carrierClient, integrationEventPublisher, merchantQueryPort,
                                orderQueryPort, defaultsPolicy, Clock.systemUTC(),
                                webhookSecurityPolicy, webhookIdempotencyPort, transactionTemplate);
        }

        @Test
        void createShipmentSavesAndPublishesEvents() {
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.createShipment(new CreateShipmentCommand("ORDER_1", "M_1", null, "U_1",
                                ADDRESS, PARCELS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND"));

                verify(shipmentRepository).save(any(Shipment.class));
                verify(shipmentItemRepository).saveAll(any(), eq("ORDER_1"), any());
                verify(shipmentEventRepository).record(any(), eq("REQUESTED"), isNull(), isNull(), any());
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void quoteReturnsConfiguredRateWhenAvailable() {
                ShippingRate rate = ShippingRate.configure("R_1", "HN",
                                BigDecimal.valueOf(25000), "VND", "<=2kg", FIXED);
                when(rateRepository.findByZoneCode("HN")).thenReturn(Optional.of(rate));

                ShippingQuoteResult result = service.quote(new QuoteShippingCommand(
                                "ORDER_1", ADDRESS, PARCELS, "VND"));

                assertThat(result.fee()).isEqualByComparingTo(BigDecimal.valueOf(25000));
                assertThat(result.source()).isEqualTo("configured-rate");
                assertThat(result.zoneCode()).isEqualTo("HN");
                verify(transactionTemplate).execute(any());
        }

        @Test
        void configuredWeightRateUsesChargeableWeightAndIgnoresFreeshipThreshold() {
                ShippingRate rate = ShippingRate.configure("R_1", "HN", BigDecimal.valueOf(30000), "VND", null,
                                1000, 500, BigDecimal.valueOf(5000), null, BigDecimal.valueOf(500000), FIXED);
                when(rateRepository.findByZoneCode("HN")).thenReturn(Optional.of(rate));
                var parcels = List.of(new QuoteShippingCommand.Parcel("sku-1",
                                1200, BigDecimal.valueOf(20), BigDecimal.valueOf(15), BigDecimal.valueOf(10), 1));

                ShippingQuoteResult regular = service.quote(new QuoteShippingCommand(
                                "ORDER_1", ADDRESS, parcels, BigDecimal.valueOf(100000), "VND"));
                ShippingQuoteResult highValue = service.quote(new QuoteShippingCommand(
                                "ORDER_1", ADDRESS, parcels, BigDecimal.valueOf(500000), "VND"));

                assertThat(regular.fee()).isEqualByComparingTo(BigDecimal.valueOf(35000));
                assertThat(highValue.fee()).isEqualByComparingTo(BigDecimal.valueOf(35000));
                verify(carrierClient, Mockito.never()).quote(any(), any(), any());
        }

        @Test
        void quoteFallsBackToCarrierWhenNoRateConfigured() {
                when(rateRepository.findByZoneCode("HN")).thenReturn(Optional.empty());
                CarrierClient.Quote carrierQuote = new CarrierClient.Quote(
                                BigDecimal.valueOf(40000), "VND", "HN", "carrier-detail",
                                Instant.now().plusSeconds(86400), Instant.now());
                when(carrierClient.quote(ADDRESS, DIMENSIONS, "VND"))
                                .thenReturn(carrierQuote);

                ShippingQuoteResult result = service.quote(new QuoteShippingCommand(
                                "ORDER_1", ADDRESS, PARCELS, "VND"));

                assertThat(result.fee()).isEqualByComparingTo(BigDecimal.valueOf(40000));
                assertThat(result.source()).isEqualTo("carrier");
        }

        @Test
        void applyCarrierWebhookThrowsWhenShipmentNotFound() {
                when(shipmentRepository.findByTrackingCode("UNKNOWN_TRACK"))
                                .thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "UNKNOWN_TRACK", "PICKED_UP", null, null, null, null, null, null, "WH_1", null)))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_NOT_FOUND.getCode());
        }

        @Test
        void applyCarrierWebhookForDeliveredPublishesIntegrationEvent() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                shipment.markPickedUp("WH_1", FIXED);
                shipment.markOutForDelivery("Driver", "0901111222", FIXED);
                shipment.pullEvents();
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "DELIVERED", null, null, null, null, "https://sig", null, null, null));

                verify(shipmentEventRepository).record(eq("S_1"), eq("DELIVERED"), isNull(), isNull(), any());
                verify(integrationEventPublisher).publishDelivered(
                                eq("S_1"), eq("ORDER_1"), any(), eq("https://sig"), any(), any(), anyBoolean());
        }

        @Test
        void applyCarrierWebhookRejectsUnknownType() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));

                assertThatThrownBy(() -> service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "UNKNOWN", null, null, null, null, null, null, null, null)))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.INVALID_ARGUMENT.getCode());
        }

        @Test
        void getReturnsShipmentForAuthorizedUser() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));

                Shipment result = service.get("S_1", "U_1");

                assertThat(result).isEqualTo(shipment);
        }

        @Test
        void findByOrderIdReturnsAuthorizedShipments() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findByOrderId("ORDER_1")).thenReturn(List.of(shipment));

                var results = service.findByOrderId("ORDER_1", "U_1");

                assertThat(results).hasSize(1);
        }

        @Test
        void resolveIssueUpdatesShipmentAndSaves() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.resolveIssue(new ResolveIssueCommand("S_1", "DELAY", "RESOLVED"));

                verify(shipmentRepository).save(shipment);
                assertThat(shipment.getIssueType()).isEqualTo("DELAY");
        }

        @Test
        void applyCarrierWebhookForVariousStatuses() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand("TRACK_1", "PICKED_UP", null, null, null, null,
                                null, null, "WH_1", null));
                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.PICKED_UP);

                service.applyCarrierWebhook(new CarrierWebhookCommand("TRACK_1", "IN_TRANSIT", "HUB", "on the way",
                                null, null, null, null, null, null));
                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.IN_TRANSIT);

                service.applyCarrierWebhook(new CarrierWebhookCommand("TRACK_1", "OUT_FOR_DELIVERY", null, null,
                                "driver", "phone", null, null, null, null));
                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.OUT_FOR_DELIVERY);
        }

        @Test
        void applyRegistrationUpdatesTrackingAndSaves() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyRegistration("S_1", new CarrierClient.Registration("TRACK_1", "CARRIER_O1", null));

                verify(shipmentRepository).save(shipment);
                assertThat(shipment.getTrackingCode()).isEqualTo("TRACK_1");
        }

        @Test
        void applyLabelUpdatesLabelUrlAndSaves() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_O1", null, FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyLabel("S_1", "https://label");

                verify(shipmentRepository).save(shipment);
                assertThat(shipment.getLabelUrl()).isEqualTo("https://label");
        }

        @Test
        void applyCancelUpdatesStatusAndSaves() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCancel("S_1", "cancelled");

                verify(shipmentRepository).save(shipment);
                verify(shipmentEventRepository).record(eq("S_1"), eq("CANCELLED"), eq("cancelled"), isNull(), any());
                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.CANCELLED);
        }

        @Test
        void applyCancelIgnoresAlreadyCancelledShipment() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.cancel("first", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));

                service.applyCancel("S_1", "second");

                verify(shipmentRepository, never()).save(any());
                verify(shipmentEventRepository, never()).record(any(), any(), any(), any(), any());
        }

        @Test
        void listEventsReturnsTimelineForBuyer() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                ShipmentTrackingEvent event = new ShipmentTrackingEvent(
                                "E_1", "S_1", "REQUESTED", null, null, FIXED.instant());
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(shipmentEventRepository.findByShipmentId("S_1")).thenReturn(List.of(event));

                assertThat(service.listEvents("S_1", "U_1")).containsExactly(event);
        }

        @Test
        void applyCarrierWebhookVerifiesSecretSuccessfully() {
                when(webhookSecurityPolicy.isAuthorized("correct-secret")).thenReturn(true);
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "PICKED_UP", null, null, null, null, null, null, "WH_1", "correct-secret"));

                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.PICKED_UP);
        }

        @Test
        void applyCarrierWebhookThrowsWhenSecretMismatches() {
                when(webhookSecurityPolicy.isAuthorized("wrong-secret")).thenReturn(false);

                assertThatThrownBy(() -> service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "PICKED_UP", null, null, null, null, null, null, "WH_1", "wrong-secret")))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_FORBIDDEN.getCode());
        }

        @Test
        void createShipmentResolvesMerchantFromOwnerWhenMerchantIdBlank() {
                when(merchantQueryPort.findMerchantIdByOwnerId("OWNER_1")).thenReturn(Optional.of("M_9"));
                when(orderQueryPort.findOrderSummary("ORDER_1"))
                                .thenReturn(Optional.of(new OrderQueryPort.OrderSummary(
                                                "ORDER_1", "U_1", "M_9",
                                                BigDecimal.valueOf(30000), "VND")));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                Shipment created = service.createShipment(new CreateShipmentCommand("ORDER_1", " ", "OWNER_1", "U_1",
                                ADDRESS, PARCELS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND"));

                assertThat(created.getMerchantId()).isEqualTo("M_9");
        }

        @Test
        void createShipmentRejectsOwnerWithoutMerchant() {
                when(merchantQueryPort.findMerchantIdByOwnerId("OWNER_X")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.createShipment(new CreateShipmentCommand(
                                "ORDER_1", null, "OWNER_X", "U_1", ADDRESS, PARCELS,
                                BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND")))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_FORBIDDEN.getCode());

                verify(shipmentRepository, never()).save(any());
        }

        @Test
        void applyRegistrationIsIdempotentWhenTrackingCodeAlreadyPresent() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_EXISTING", "CARRIER_1", null, FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));

                Shipment result = service.applyRegistration("S_1",
                                new CarrierClient.Registration("TRACK_NEW", "CARRIER_2", null));

                assertThat(result.getTrackingCode()).isEqualTo("TRACK_EXISTING");
                verify(shipmentRepository, never()).save(any());
                verify(eventPublisher, never()).publish(anyCollection());
        }

        @Test
        void applyCarrierWebhookForDeliveryFailedPublishesIntegrationEvent() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                shipment.markPickedUp("WH_1", FIXED);
                shipment.markOutForDelivery("Driver", "0901111222", FIXED);
                shipment.pullEvents();
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "DELIVERY_FAILED", null, null, null, null, null,
                                "customer unreachable", null, null));

                verify(integrationEventPublisher).publishDeliveryFailed(
                                eq("S_1"), eq("ORDER_1"), eq("U_1"), eq("customer unreachable"), anyInt());
        }

        @Test
        void applyCarrierWebhookForPickedUpPublishesDispatchedEvent() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                shipment.pullEvents();
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "PICKED_UP", null, null, null, null, null, null, "WH_1", null));

                verify(integrationEventPublisher).publishDispatched("S_1", "ORDER_1", "TRACK_1");
        }

        @Test
        void applyCarrierWebhookForReturnedPublishesIntegrationEvent() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                shipment.markPickedUp("WH_1", FIXED);
                shipment.pullEvents();
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "RETURNED", null, null, null, null, null, "refused", null, null));

                verify(integrationEventPublisher).publishReturned(
                                "S_1", "ORDER_1", "U_1", "M_1", "refused");
        }

        @Test
        void applyCarrierWebhookRetriesFailedDelivery() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                shipment.markPickedUp("WH_1", FIXED);
                shipment.markOutForDelivery("Driver", "0901111222", FIXED);
                shipment.recordDeliveryFailure("nobody home", FIXED);
                shipment.pullEvents();
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "RETRY", null, null, null, null, null, null, null, null));

                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.OUT_FOR_DELIVERY);
        }

        @Test
        void applyCarrierWebhookSkipsSecretCheckWhenNoSecretConfigured() {
                when(webhookSecurityPolicy.isAuthorized(null)).thenReturn(true);
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                shipment.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
                when(shipmentRepository.findByTrackingCode("TRACK_1")).thenReturn(Optional.of(shipment));
                when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

                service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "PICKED_UP", null, null, null, null, null, null, "WH_1", null));

                assertThat(shipment.getStatus())
                                .isEqualTo(ShipmentStatus.PICKED_UP);
        }

        @Test
        void applyCarrierWebhookRejectsMissingSecretWhenConfigured() {
                when(webhookSecurityPolicy.isAuthorized(null)).thenReturn(false);

                assertThatThrownBy(() -> service.applyCarrierWebhook(new CarrierWebhookCommand(
                                "TRACK_1", "PICKED_UP", null, null, null, null, null, null, "WH_1", null)))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_FORBIDDEN.getCode());
        }

        @Test
        void quoteDefaultsCurrencyToVndWhenCommandCurrencyIsNull() {
                when(rateRepository.findByZoneCode("HN")).thenReturn(Optional.empty());
                when(carrierClient.quote(ADDRESS, DIMENSIONS, "VND"))
                                .thenReturn(new CarrierClient.Quote(BigDecimal.valueOf(40000), "VND", "HN",
                                                "carrier-detail", null, null));

                ShippingQuoteResult result = service.quote(new QuoteShippingCommand(
                                "ORDER_1", ADDRESS, PARCELS, null));

                assertThat(result.currency()).isEqualTo("VND");
                verify(carrierClient).quote(ADDRESS, DIMENSIONS, "VND");
        }

        @Test
        void getRejectsViewerThatIsNeitherBuyerNorSellingMerchant() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(merchantQueryPort.findMerchantIdByOwnerId("STRANGER")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.get("S_1", "STRANGER"))
                                .isInstanceOf(ShippingException.class);
        }

        @Test
        void getAllowsOwningMerchantToView() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));
                when(merchantQueryPort.findMerchantIdByOwnerId("OWNER_1")).thenReturn(Optional.of("M_1"));

                assertThat(service.get("S_1", "OWNER_1")).isEqualTo(shipment);
        }

        @Test
        void getThrowsWhenShipmentMissing() {
                when(shipmentRepository.findById("MISSING")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.get("MISSING", "U_1"))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_NOT_FOUND.getCode());
        }

        @Test
        void findByOrderIdFiltersOutShipmentsTheViewerCannotSee() {
                Shipment mine = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                Shipment other = Shipment.request("S_2", "ORDER_1", "M_2", "U_2",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findByOrderId("ORDER_1")).thenReturn(List.of(mine, other));
                when(merchantQueryPort.findMerchantIdByOwnerId("U_1")).thenReturn(Optional.empty());

                assertThat(service.findByOrderId("ORDER_1", "U_1")).containsExactly(mine);
        }

        @Test
        void findByOrderIdSkipsMerchantLookupForAnonymousViewer() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findByOrderId("ORDER_1")).thenReturn(List.of(shipment));

                assertThat(service.findByOrderId("ORDER_1", null)).isEmpty();
                verify(merchantQueryPort, never()).findMerchantIdByOwnerId(any());
        }

        @Test
        void loadShipmentReturnsShipmentWithoutViewerCheck() {
                Shipment shipment = Shipment.request("S_1", "ORDER_1", "M_1", "U_1",
                                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
                when(shipmentRepository.findById("S_1")).thenReturn(Optional.of(shipment));

                assertThat(service.loadShipment("S_1")).isEqualTo(shipment);
                verifyNoInteractions(merchantQueryPort);
        }

        @Test
        void loadShipmentThrowsWhenMissing() {
                when(shipmentRepository.findById("MISSING")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.loadShipment("MISSING"))
                                .isInstanceOf(ShippingException.class)
                                .extracting("errorCode")
                                .isEqualTo(ShippingErrorCode.SHIPMENT_NOT_FOUND.getCode());
        }
}
