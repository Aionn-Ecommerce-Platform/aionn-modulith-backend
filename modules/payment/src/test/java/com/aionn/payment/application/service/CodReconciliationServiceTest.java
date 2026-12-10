package com.aionn.payment.application.service;

import com.aionn.contracts.port.ordering.OrderQueryPort;
import com.aionn.payment.application.dto.common.PageResult;
import com.aionn.payment.application.port.out.CodReconciliationPersistencePort;
import com.aionn.payment.domain.exception.PaymentErrorCode;
import com.aionn.payment.domain.exception.PaymentException;
import com.aionn.payment.domain.model.CodReconciliation;
import com.aionn.payment.domain.valueobject.CodReconciliationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CodReconciliationServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);
    private static final String ORDER_ID = "ORDER_1";
    private static final String MERCHANT_ID = "M_1";

    @Mock
    private CodReconciliationPersistencePort codRepo;
    @Mock
    private OrderQueryPort orderQueryPort;
    @Mock
    private SettlementService settlementService;

    private CodReconciliationService service;

    @BeforeEach
    void setUp() {
        service = new CodReconciliationService(codRepo, orderQueryPort, settlementService, CLOCK);
    }

    private static OrderQueryPort.OrderSummary order(String paymentMethodId) {
        return new OrderQueryPort.OrderSummary(ORDER_ID, "U_1", MERCHANT_ID,
                BigDecimal.valueOf(120_000), "VND", "APPROVED", paymentMethodId);
    }

    private static CodReconciliation cod() {
        return CodReconciliation.pending("COD_1", ORDER_ID, "SHIP_1", MERCHANT_ID,
                "TRACK_1", BigDecimal.valueOf(120_000), "VND", CLOCK);
    }

    @Test
    void registerShipmentIgnoresBlankOrder() {
        service.registerShipment("SHIP_1", " ", "TRACK_1");

        verify(codRepo, never()).save(any());
    }

    @Test
    void registerShipmentIgnoresDuplicateOrder() {
        when(codRepo.findByOrderId(ORDER_ID)).thenReturn(Optional.of(cod()));

        service.registerShipment("SHIP_1", ORDER_ID, "TRACK_1");

        verify(codRepo, never()).save(any());
    }

    @Test
    void registerShipmentIgnoresMissingOrNonCodOrder() {
        when(codRepo.findByOrderId(ORDER_ID)).thenReturn(Optional.empty());
        when(orderQueryPort.findOrderSummary(ORDER_ID)).thenReturn(Optional.empty());

        service.registerShipment("SHIP_1", ORDER_ID, "TRACK_1");
        verify(codRepo, never()).save(any());

        when(orderQueryPort.findOrderSummary(ORDER_ID)).thenReturn(Optional.of(order("VNPAY")));
        service.registerShipment("SHIP_1", ORDER_ID, "TRACK_1");
        verify(codRepo, never()).save(any());
    }

    @Test
    void registerShipmentCreatesPendingCodForCodOrder() {
        when(codRepo.findByOrderId(ORDER_ID)).thenReturn(Optional.empty());
        when(orderQueryPort.findOrderSummary(ORDER_ID)).thenReturn(Optional.of(order("COD")));
        when(codRepo.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.registerShipment("SHIP_1", ORDER_ID, "TRACK_1");

        verify(codRepo).save(any(CodReconciliation.class));
    }

    @Test
    void reconcileThrowsWhenCodDoesNotExist() {
        when(codRepo.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reconcile("missing", BigDecimal.TEN, null, null, null))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND.getCode());
    }

    @Test
    void reconcileRemittedCodReleasesSettlement() {
        CodReconciliation existing = cod();
        when(codRepo.findById("COD_1")).thenReturn(Optional.of(existing));
        when(codRepo.save(existing)).thenReturn(existing);

        CodReconciliation result = service.reconcile("COD_1", BigDecimal.valueOf(120_000),
                BigDecimal.valueOf(5_000), "REF_1", "received");

        assertThat(result.getStatus()).isEqualTo(CodReconciliationStatus.REMITTED);
        assertThat(result.getNetAmount()).isEqualByComparingTo(BigDecimal.valueOf(115_000));
        verify(settlementService).releaseCod(ORDER_ID);
    }

    @Test
    void reconcileMismatchDoesNotReleaseSettlement() {
        CodReconciliation existing = cod();
        when(codRepo.findById("COD_1")).thenReturn(Optional.of(existing));
        when(codRepo.save(existing)).thenReturn(existing);

        CodReconciliation result = service.reconcile("COD_1", BigDecimal.valueOf(100_000),
                BigDecimal.ZERO, null, "short");

        assertThat(result.getStatus()).isEqualTo(CodReconciliationStatus.MISMATCH);
        verify(settlementService, never()).releaseCod(anyString());
    }

    @Test
    void listPagedUsesStatusFilterWhenProvided() {
        when(codRepo.search("REMITTED", null, 0, 20)).thenReturn(List.of(cod()));
        when(codRepo.countSearch("REMITTED", null)).thenReturn(1L);

        PageResult<CodReconciliation> rows = service.listPaged("remitted", null, 0, 20);

        assertThat(rows.content()).hasSize(1);
        assertThat(rows.totalElements()).isEqualTo(1);
        verify(codRepo).search("REMITTED", null, 0, 20);
    }

    @Test
    void listPagedPassesNullFilterWhenStatusIsBlank() {
        when(codRepo.search(null, "cod", 0, 20)).thenReturn(List.of(cod()));
        when(codRepo.countSearch(null, "cod")).thenReturn(1L);

        service.listPaged(" ", "cod", 0, 20);

        verify(codRepo).search(null, "cod", 0, 20);
    }
}
