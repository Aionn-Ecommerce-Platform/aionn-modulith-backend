package com.aionn.shipping.domain.model;

import com.aionn.shipping.domain.event.ShipmentEvents;
import com.aionn.shipping.domain.exception.ShippingErrorCode;
import com.aionn.shipping.domain.exception.ShippingException;
import com.aionn.shipping.domain.valueobject.ShipmentAddress;
import com.aionn.shipping.domain.valueobject.ShipmentDimensions;
import com.aionn.shipping.domain.valueobject.ShipmentStatus;
import com.aionn.shipping.domain.valueobject.ShipmentType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShipmentTest {

    private static final ShipmentAddress ADDRESS = new ShipmentAddress(
            "John Doe", "0912345678", "123 Main", "00001", "001", "01", "VN");
    private static final ShipmentDimensions DIMENSIONS = new ShipmentDimensions(
            500, BigDecimal.valueOf(20), BigDecimal.valueOf(15), BigDecimal.valueOf(10));

    private Shipment newRequested() {
        return Shipment.request("S_1", "ORDER_1", "M_1", "U_1", ADDRESS, DIMENSIONS,
                BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED);
    }

    @Test
    void requestSetsStatusRequestedAndEmitsEvent() {
        Shipment s = newRequested();

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.REQUESTED);
        assertThat(s.getOrderId()).isEqualTo("ORDER_1");
        assertThat(s.peekEvents())
                .anyMatch(env -> env.payload() instanceof ShipmentEvents.ShipmentRequested);
    }

    @Test
    void requestRejectsBlankOrderId() {
        assertThatThrownBy(() -> Shipment.request("S_1", " ", "M_1", "U_1",
                ADDRESS, DIMENSIONS, BigDecimal.ZERO, BigDecimal.valueOf(30000), "VND", FIXED))
                .isInstanceOf(ShippingException.class)
                .extracting("errorCode")
                .isEqualTo(ShippingErrorCode.INVALID_ARGUMENT.getCode());
    }

    @Test
    void normalizeCodAmountZeroesAnUnregisteredShipment() {
        Shipment s = Shipment.request("S_1", "ORDER_1", "M_1", "U_1", ADDRESS, DIMENSIONS,
                BigDecimal.valueOf(30000), BigDecimal.valueOf(30000), "VND", FIXED);

        assertThat(s.getCodAmount()).isEqualByComparingTo(BigDecimal.valueOf(30000));

        s.normalizeCodAmount(BigDecimal.ZERO);

        assertThat(s.getCodAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void normalizeCodAmountIgnoresAnAlreadyRegisteredShipment() {
        Shipment s = Shipment.request("S_1", "ORDER_1", "M_1", "U_1", ADDRESS, DIMENSIONS,
                BigDecimal.valueOf(30000), BigDecimal.valueOf(30000), "VND", FIXED);
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);

        s.normalizeCodAmount(BigDecimal.ZERO);

        assertThat(s.getCodAmount()).isEqualByComparingTo(BigDecimal.valueOf(30000));
    }

    @Test
    void registerWithCarrierTransitionsToRegistered() {
        Shipment s = newRequested();
        s.pullEvents();

        s.registerWithCarrier("TRACK_1", "CARRIER_1", Instant.now().plusSeconds(86400), FIXED);

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.REGISTERED);
        assertThat(s.getTrackingCode()).isEqualTo("TRACK_1");
        assertThat(s.peekEvents())
                .anyMatch(env -> env.payload() instanceof ShipmentEvents.ShipmentRegistered);
    }

    @Test
    void fetchLabelRequiresRegisteredOrPickedUpStatus() {
        Shipment s = newRequested();

        assertThatThrownBy(() -> s.fetchLabel("https://label", FIXED))
                .isInstanceOf(ShippingException.class)
                .extracting("errorCode")
                .isEqualTo(ShippingErrorCode.SHIPMENT_INVALID_STATE.getCode());
    }

    @Test
    void cancelRejectedAfterPickup() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);

        assertThatThrownBy(() -> s.cancel("buyer", FIXED))
                .isInstanceOf(ShippingException.class)
                .extracting("errorCode")
                .isEqualTo(ShippingErrorCode.SHIPMENT_ALREADY_PICKED_UP.getCode());
    }

    @Test
    void cancelTransitionsToCancelledFromRequested() {
        Shipment s = newRequested();
        s.pullEvents();

        s.cancel("buyer", FIXED);

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
        assertThat(s.peekEvents())
                .anyMatch(env -> env.payload() instanceof ShipmentEvents.ShipmentCancelled);
    }

    @Test
    void ensureViewableAllowsBuyerAndSeller() {
        Shipment s = newRequested();

        assertThatCode(() -> s.ensureViewableBy("U_1", null)).doesNotThrowAnyException();
        assertThatCode(() -> s.ensureViewableBy(null, "M_1")).doesNotThrowAnyException();
    }

    @Test
    void ensureViewableRejectsThirdParty() {
        Shipment s = newRequested();

        assertThatThrownBy(() -> s.ensureViewableBy("OTHER_USER", "OTHER_MERCHANT"))
                .isInstanceOf(ShippingException.class)
                .extracting("errorCode")
                .isEqualTo(ShippingErrorCode.SHIPMENT_FORBIDDEN.getCode());
    }

    @Test
    void recordDeliveryFailureIncrementsAttemptCount() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.markOutForDelivery("Driver", "0901111222", FIXED);
        s.pullEvents();

        s.recordDeliveryFailure("buyer-not-home", FIXED);

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.DELIVERY_FAILED);
        assertThat(s.getAttemptCount()).isEqualTo(1);
        assertThat(s.getLastFailureReason()).isEqualTo("buyer-not-home");
    }

    @Test
    void markDeliveredEmitsDeliveredEvent() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.markOutForDelivery("Driver", "0901111222", FIXED);
        s.pullEvents();

        s.markDelivered("https://signature", FIXED);

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(s.getDeliveredAt()).isNotNull();
        assertThat(s.peekEvents())
                .anyMatch(env -> env.payload() instanceof ShipmentEvents.ShipmentDelivered);
    }

    @Test
    void ensureOwnedByMerchantAllowsCorrectMerchant() {
        Shipment s = newRequested();

        assertThatCode(() -> s.ensureOwnedByMerchant("M_1")).doesNotThrowAnyException();
    }

    @Test
    void ensureOwnedByMerchantRejectsWrongMerchant() {
        Shipment s = newRequested();
        assertThatThrownBy(() -> s.ensureOwnedByMerchant("WRONG_MERCHANT"))
                .isInstanceOf(ShippingException.class)
                .extracting("errorCode")
                .isEqualTo(ShippingErrorCode.SHIPMENT_FORBIDDEN.getCode());
    }

    @Test
    void fetchLabelWorksOnRegisteredStatus() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.fetchLabel("https://label-url", FIXED);
        assertThat(s.getLabelUrl()).isEqualTo("https://label-url");
    }

    @Test
    void updateInTransitStatusWorksOnPickedUpStatus() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.updateInTransitStatus("HUB_1", "at hub", FIXED);
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        assertThat(s.getCurrentLocation()).isEqualTo("HUB_1");
    }

    @Test
    void repeatedInTransitUpdateKeepsFirstTimestamp() {
        Clock later = Clock.fixed(FIXED.instant().plusSeconds(3600), FIXED.getZone());
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.updateInTransitStatus("HUB_1", "at hub", FIXED);
        Instant firstTransitAt = s.getInTransitAt();

        s.updateInTransitStatus("HUB_2", "moved", later);

        assertThat(s.getInTransitAt()).isEqualTo(firstTransitAt);
        assertThat(s.getCurrentLocation()).isEqualTo("HUB_2");
    }

    @Test
    void repeatedOutForDeliveryUpdateIsIgnored() {
        Clock later = Clock.fixed(FIXED.instant().plusSeconds(3600), FIXED.getZone());
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.markOutForDelivery("Driver A", "090", FIXED);
        Instant firstOutForDeliveryAt = s.getOutForDeliveryAt();

        s.markOutForDelivery("Driver B", "091", later);

        assertThat(s.getOutForDeliveryAt()).isEqualTo(firstOutForDeliveryAt);
        assertThat(s.getShipperName()).isEqualTo("Driver A");
    }

    @Test
    void retryDeliveryWorksOnDeliveryFailure() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.markOutForDelivery("Driver", "090", FIXED);
        s.recordDeliveryFailure("failed", FIXED);
        s.retryDelivery(FIXED);
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.OUT_FOR_DELIVERY);
    }

    @Test
    void markReturnedTransitionsToReturned() {
        Shipment s = newRequested();
        s.registerWithCarrier("TRACK_1", "CARRIER_1", null, FIXED);
        s.markPickedUp("WH_1", FIXED);
        s.markReturned("customer rejected", FIXED);
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.RETURNED);
    }

    @Test
    void resolveIssueSavesDetails() {
        Shipment s = newRequested();
        s.resolveIssue("DELAY", "refunded delivery fee", FIXED);
        assertThat(s.getIssueType()).isEqualTo("DELAY");
        assertThat(s.getIssueResolution()).isEqualTo("refunded delivery fee");
    }

    @Test
    void isCancellableReturnsTrueForRequested() {
        Shipment s = newRequested();
        assertThat(s.isCancellable()).isTrue();
    }

    @Test
    void requestReturnCreatesReverseShipmentWithCustomerOrigin() {
        Shipment s = Shipment.requestReturn(
                "RET_1", "RETURN_1", "ORDER_1", "M_1", "U_1",
                ADDRESS, ADDRESS, DIMENSIONS, BigDecimal.valueOf(25000), "VND",
                "WH_1", FIXED);

        assertThat(s.getType()).isEqualTo(ShipmentType.RETURN);
        assertThat(s.getReturnId()).isEqualTo("RETURN_1");
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.REQUESTED);
        assertThat(s.getShippingFee()).isEqualByComparingTo(BigDecimal.valueOf(25000));
        assertThat(s.getWarehouseId()).isEqualTo("WH_1");
        assertThat(s.peekEvents())
                .anyMatch(env -> env.payload() instanceof ShipmentEvents.ShipmentRequested);
    }

    @Test
    void requestReturnRequiresReturnIdAndAddresses() {
        assertThatThrownBy(() -> Shipment.requestReturn(
                "RET_1", " ", "ORDER_1", "M_1", "U_1",
                ADDRESS, ADDRESS, DIMENSIONS, BigDecimal.ZERO, "VND", "WH_1", FIXED))
                .isInstanceOf(ShippingException.class);

        assertThatThrownBy(() -> Shipment.requestReturn(
                "RET_1", "RETURN_1", "ORDER_1", "M_1", "U_1",
                null, ADDRESS, DIMENSIONS, BigDecimal.ZERO, "VND", "WH_1", FIXED))
                .isInstanceOf(ShippingException.class);

        assertThatThrownBy(() -> Shipment.requestReturn(
                "RET_1", "RETURN_1", "ORDER_1", "M_1", "U_1",
                ADDRESS, null, DIMENSIONS, BigDecimal.ZERO, "VND", "WH_1", FIXED))
                .isInstanceOf(ShippingException.class);
    }
}
