package com.aionn.catalog.application.service;

import com.aionn.catalog.application.dto.merchant.command.ActivateMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.SuspendMerchantCommand;
import com.aionn.catalog.application.port.out.observability.CatalogMetricsPort;
import com.aionn.sharedkernel.domain.vo.OffsetPagination;
import java.time.ZoneOffset;

import com.aionn.catalog.application.dto.merchant.command.CloseMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.RegisterMerchantCommand;
import com.aionn.catalog.application.dto.merchant.command.UpdateMerchantProfileCommand;
import com.aionn.catalog.application.port.out.merchant.MerchantPersistencePort;
import com.aionn.catalog.domain.exception.CatalogErrorCode;
import com.aionn.catalog.domain.exception.CatalogException;
import com.aionn.catalog.domain.model.Merchant;
import com.aionn.sharedkernel.application.port.EventPublisher;
import com.aionn.contracts.port.identity.AddressLookupPort;
import com.aionn.contracts.port.identity.KycVerificationPort;
import com.aionn.contracts.port.identity.UserRoleCommandPort;
import com.aionn.contracts.port.ordering.OrderQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static com.aionn.sharedkernel.testing.fixture.TestClocks.FIXED;

@ExtendWith(MockitoExtension.class)
class MerchantServiceTest {

        @Mock
        private MerchantPersistencePort merchantPersistencePort;
        @Mock
        private EventPublisher eventPublisher;
        @Mock
        private OrderQueryPort orderQueryPort;
        @Mock
        private AddressLookupPort addressLookupPort;
        @Mock
        private KycVerificationPort kycVerificationPort;
        @Mock
        private UserRoleCommandPort userRoleCommandPort;
        @Mock
        private CatalogMetricsPort metricsPort;

        @Spy
        private Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

        @InjectMocks
        private MerchantService merchantService;

        @BeforeEach
        void allowKyc() {
                Mockito.lenient().when(kycVerificationPort.isApproved(any())).thenReturn(true);
        }

        @Test
        void registerPersistsAndPublishesEvent() {
                when(merchantPersistencePort.existsByOwnerId("owner-1")).thenReturn(false);
                when(addressLookupPort.resolveProvince("01"))
                                .thenReturn(Optional.of(new AddressLookupPort.ResolvedProvince("01", "Ha Noi")));
                when(merchantPersistencePort.save(any(Merchant.class))).thenAnswer(inv -> inv.getArgument(0));

                Merchant result = merchantService.register(registerCommand());

                assertThat(result.getName()).isEqualTo("Acme");
                verify(merchantPersistencePort).save(any(Merchant.class));
                verify(userRoleCommandPort).ensureRole("owner-1", "MERCHANT");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void registerRejectsUnapprovedKyc() {
                when(merchantPersistencePort.existsByOwnerId("owner-1")).thenReturn(false);
                when(kycVerificationPort.isApproved("owner-1")).thenReturn(false);

                assertThatThrownBy(() -> merchantService.register(registerCommand()))
                                .isInstanceOf(CatalogException.class)
                                .hasMessageContaining("KYC")
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());

                verify(merchantPersistencePort, never()).save(any());
        }

        @Test
        void registerAllowsMissingPickupAddress() {
                when(merchantPersistencePort.existsByOwnerId("owner-1")).thenReturn(false);
                when(addressLookupPort.resolveProvince("01"))
                                .thenReturn(Optional.of(new AddressLookupPort.ResolvedProvince("01", "Ha Noi")));
                when(merchantPersistencePort.save(any(Merchant.class))).thenAnswer(inv -> inv.getArgument(0));

                Merchant result = merchantService.register(new RegisterMerchantCommand(
                                "owner-1", "Acme", null, "01", "INDIVIDUAL", null,
                                null, "+84912345678", true));

                assertThat(result.getPickupAddress()).isNull();
        }

        @Test
        void registerThrowsWhenOwnerAlreadyHasMerchant() {
                when(merchantPersistencePort.existsByOwnerId("owner-1")).thenReturn(true);

                assertThatThrownBy(() -> merchantService.register(registerCommand()))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_ALREADY_EXISTS.getCode());

                verify(merchantPersistencePort, never()).save(any());
        }

        @Test
        void updateProfileResolvesProvinceAndPersists() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(addressLookupPort.resolveProvince("01"))
                                .thenReturn(Optional.of(new AddressLookupPort.ResolvedProvince("01", "Ha Noi")));
                when(merchantPersistencePort.save(merchant)).thenReturn(merchant);

                Merchant result = merchantService.updateProfile(new UpdateMerchantProfileCommand(
                                "m-1", "owner-1", "Acme Pro", null, null, "01"));

                assertThat(result.getName()).isEqualTo("Acme Pro");
                assertThat(merchant.getProvinceCode()).isEqualTo("01");
                assertThat(merchant.getProvinceName()).isEqualTo("Ha Noi");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void updateProfileThrowsWhenNotOwner() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));

                assertThatThrownBy(() -> merchantService.updateProfile(new UpdateMerchantProfileCommand(
                                "m-1", "intruder", "Hack", null, null, null)))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_FORBIDDEN.getCode());
        }

        @Test
        void closeRejectsWhenOpenOrdersExist() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.updateProfile("Acme", null, null, null, null, FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(orderQueryPort.hasOpenOrdersForMerchant("m-1")).thenReturn(true);

                assertThatThrownBy(() -> merchantService.close(new CloseMerchantCommand("m-1", "owner-1", "stop")))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_HAS_OPEN_ORDERS.getCode());
        }

        @Test
        void getThrowsWhenMerchantMissing() {
                when(merchantPersistencePort.findById("missing")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> merchantService.get("missing"))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_NOT_FOUND.getCode());
        }

        @Test
        void suspendChangesStatusAndPublishesEvent() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.updateProfile("Acme", "logo", "desc", null, null, FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(merchantPersistencePort.save(merchant)).thenReturn(merchant);

                Merchant result = merchantService.suspend(
                                new SuspendMerchantCommand(
                                                "m-1", "admin-1", "violation"));

                assertThat(result.getName()).isEqualTo("Acme");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void activateReenablesSuspendedMerchant() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.updateProfile("Acme", "logo", "desc", null, null, FIXED);
                merchant.suspend("admin-1", "violation", FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(merchantPersistencePort.save(merchant)).thenReturn(merchant);

                Merchant result = merchantService.activate(
                                new ActivateMerchantCommand(
                                                "m-1", "admin-1", "reinstate"));

                assertThat(result.getName()).isEqualTo("Acme");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void activateRejectsIncompleteOnboarding() {
                Merchant merchant = Merchant.register("m-2", "owner-2", "Incomplete", null,
                                "01", "Ha Noi", "HOUSEHOLD", null, null, null, null,
                                FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-2")).thenReturn(Optional.of(merchant));

                assertThatThrownBy(() -> merchantService.activate(
                                new ActivateMerchantCommand("m-2", "admin-1", "go live")))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.INVALID_ARGUMENT.getCode());
        }

        @Test
        void adminCloseSkipsOwnerCheckAndClosesMerchant() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.updateProfile("Acme", null, null, null, null, FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(orderQueryPort.hasOpenOrdersForMerchant("m-1")).thenReturn(false);
                when(merchantPersistencePort.save(merchant)).thenReturn(merchant);

                Merchant result = merchantService.close(
                                new CloseMerchantCommand("m-1", "admin-1", "policy", true));

                assertThat(result.getStatus().name()).isEqualTo("CLOSED");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void closeSucceedsWhenNoOpenOrders() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                merchant.updateProfile("Acme", null, null, null, null, FIXED);
                merchant.pullEvents();
                when(merchantPersistencePort.findById("m-1")).thenReturn(Optional.of(merchant));
                when(orderQueryPort.hasOpenOrdersForMerchant("m-1")).thenReturn(false);
                when(merchantPersistencePort.save(merchant)).thenReturn(merchant);

                Merchant result = merchantService.close(new CloseMerchantCommand("m-1", "owner-1", "stop"));

                assertThat(result.getName()).isEqualTo("Acme");
                verify(eventPublisher).publish(anyCollection());
        }

        @Test
        void getByOwnerReturnsResult() {
                Merchant merchant = Merchant.register("m-1", "owner-1", "Acme", null,
                                "01", "Ha Noi", "INDIVIDUAL", null, "12 Test Street",
                                "+84912345678", FIXED.instant(), FIXED);
                when(merchantPersistencePort.findByOwnerId("owner-1")).thenReturn(Optional.of(merchant));

                Merchant result = merchantService.getByOwner("owner-1");

                assertThat(result.getMerchantId()).isEqualTo("m-1");
                assertThat(result.getName()).isEqualTo("Acme");
        }

        @Test
        void getByOwnerThrowsWhenMissing() {
                when(merchantPersistencePort.findByOwnerId("owner-missing")).thenReturn(Optional.empty());

                assertThatThrownBy(() -> merchantService.getByOwner("owner-missing"))
                                .isInstanceOf(CatalogException.class)
                                .extracting("errorCode")
                                .isEqualTo(CatalogErrorCode.MERCHANT_NOT_FOUND.getCode());
        }

        @Test
        void listWithSearchAndProvinceUsesPagedResults() {
                OffsetPagination pagination = OffsetPagination.of(0, 12);
                when(merchantPersistencePort.search(pagination, "shop", "P1"))
                                .thenReturn(new MerchantPersistencePort.MerchantPage(List.of(), 2L));

                var result = merchantService.list(pagination, "shop", "P1");

                assertThat(result.totalElements()).isEqualTo(2L);
                assertThat(result.content()).isEmpty();
        }

        private static RegisterMerchantCommand registerCommand() {
                return new RegisterMerchantCommand(
                                "owner-1", "Acme", null, "01", "INDIVIDUAL", null,
                                "12 Test Street", "+84912345678", true);
        }
}
