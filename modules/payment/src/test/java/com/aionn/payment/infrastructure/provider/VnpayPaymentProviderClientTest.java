package com.aionn.payment.infrastructure.provider;

import com.aionn.payment.domain.exception.PaymentException;
import java.lang.reflect.Field;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.SSLSession;
import java.util.SortedMap;
import java.util.stream.Collectors;
import java.util.TreeMap;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import com.aionn.payment.application.port.out.PaymentProviderClient;
import com.aionn.payment.domain.valueobject.PaymentGatewayKind;
import com.aionn.payment.infrastructure.provider.config.VnpayProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class VnpayPaymentProviderClientTest {

    @Mock
    private VnpayProperties properties;
    @Mock
    private ObjectMapper objectMapper;

    private VnpayPaymentProviderClient client;

    @BeforeEach
    void setUp() {
        client = new VnpayPaymentProviderClient(properties, objectMapper, Clock.systemUTC());
    }

    @Test
    void kindShouldReturnVnpay() {
        assertEquals(PaymentGatewayKind.VNPAY, client.kind());
    }

    @Test
    void authorizeShouldGenerateValidPaymentUrl() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.hashSecret()).thenReturn("SECRET123");
        when(properties.payUrl()).thenReturn("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        when(properties.command()).thenReturn("pay");
        when(properties.currCode()).thenReturn("VND");

        PaymentProviderClient.AuthorizationRequest request = new PaymentProviderClient.AuthorizationRequest(
                "pay-123", "order-456", "user-789", "merch-1", "pm-1", BigDecimal.valueOf(100000), "VND", "key-1", "http://return");

        PaymentProviderClient.Authorization auth = client.authorize(request);

        assertNotNull(auth);
        assertEquals("pay-123", auth.transactionNo());
        assertFalse(auth.captured());
        assertTrue(auth.authUrl().startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"));
    }

    @Test
    void authorizeShouldThrowWhenNotConfigured() {
        when(properties.tmnCode()).thenReturn(null);

        assertThrows(PaymentException.class,
                () -> client.authorize(new PaymentProviderClient.AuthorizationRequest(
                        "pay-1", "order-1", "user-1", null, null, BigDecimal.TEN, "VND", "k", null)));
    }

    @Test
    void verifyAndParseShouldRejectMissingSignature() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET123");

        PaymentProviderClient.WebhookEvent event = client.verifyAndParse("vnp_Amount=10000", null);

        assertNotNull(event);
        assertEquals("MISSING_SIGNATURE", event.errorCode());
    }

    @Test
    void verifyAndParseShouldRejectInvalidSignature() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET123");

        String body = "vnp_Amount=10000&vnp_TxnRef=pay-1&vnp_ResponseCode=00&vnp_SecureHash=INVALID_HASH";
        PaymentProviderClient.WebhookEvent event = client.verifyAndParse(body, null);

        assertNotNull(event);
        assertEquals("SIGNATURE_INVALID", event.errorCode());
    }

    @Test
    void verifyAndParseShouldReturnSuccessEventForValidSignature() {
        String secret = "TESTSECRET";
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn(secret);
        when(properties.currCode()).thenReturn("VND");

        SortedMap<String, String> params = new TreeMap<>();
        params.put("vnp_Amount", "10000000");
        params.put("vnp_TxnRef", "pay-123");
        params.put("vnp_TransactionNo", "txn-456");
        params.put("vnp_ResponseCode", "00");

        String hashData = params.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String computedHash = VnpayPaymentProviderClient.hmacSHA512(secret, hashData);

        String body = hashData + "&vnp_SecureHash=" + URLEncoder.encode(computedHash, StandardCharsets.UTF_8);
        PaymentProviderClient.WebhookEvent event = client.verifyAndParse(body, null);

        assertNotNull(event);
        assertTrue(event.success());
        assertEquals("pay-123", event.paymentId());
        assertEquals("txn-456", event.transactionNo());
    }

    @Test
    void verifyAndParseShouldReturnFailedEventForNonZeroResponseCode() {
        String secret = "TESTSECRET";
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn(secret);
        when(properties.currCode()).thenReturn("VND");

        SortedMap<String, String> params = new TreeMap<>();
        params.put("vnp_Amount", "10000000");
        params.put("vnp_TxnRef", "pay-123");
        params.put("vnp_ResponseCode", "24");

        String hashData = params.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String computedHash = VnpayPaymentProviderClient.hmacSHA512(secret, hashData);

        String body = hashData + "&vnp_SecureHash=" + URLEncoder.encode(computedHash, StandardCharsets.UTF_8);
        PaymentProviderClient.WebhookEvent event = client.verifyAndParse(body, null);

        assertNotNull(event);
        assertFalse(event.success());
        assertEquals("VNPAY_24", event.errorCode());
    }

    @Test
    void supportsTimeoutAndUsesExpiryWindowWithGrace() {
        when(properties.expireMinutes()).thenReturn(15);

        assertTrue(client.supportsTimeout());
        assertEquals(java.time.Duration.ofMinutes(20), client.localExpiryWindow());
    }

    @Test
    void generateInvoiceShouldReturnFormattedUrl() {
        String url = client.generateInvoice("pay-123", "order-456", BigDecimal.TEN, "VND");
        assertNotNull(url);
        assertTrue(url.contains("pay-123"));
    }

    @Test
    void hmacSHA512ShouldReturnConsistentHash() {
        String hash1 = VnpayPaymentProviderClient.hmacSHA512("secret", "data");
        String hash2 = VnpayPaymentProviderClient.hmacSHA512("secret", "data");
        assertEquals(hash1, hash2);
        assertFalse(hash1.isEmpty());
    }

    @Test
    void verifyAndParseShouldHandleEmptyBody() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET");

        PaymentProviderClient.WebhookEvent event = client.verifyAndParse("", null);
        assertNotNull(event);
        assertEquals("MISSING_SIGNATURE", event.errorCode());
    }

    @Test
    void authorizeShouldThrowWhenHashSecretNotConfigured() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn(null);

        assertThrows(PaymentException.class,
                () -> client.authorize(new PaymentProviderClient.AuthorizationRequest(
                        "pay-1", "order-1", "user-1", null, null, BigDecimal.TEN, "VND", "k", null)));
    }

    @Test
    void authorizeShouldUseDefaultReturnUrlWhenNotProvidedInRequest() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.hashSecret()).thenReturn("SECRET");
        when(properties.payUrl()).thenReturn("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        when(properties.command()).thenReturn("pay");
        when(properties.currCode()).thenReturn("VND");
        when(properties.locale()).thenReturn("vn");
        when(properties.returnUrl()).thenReturn("http://default-return");

        PaymentProviderClient.AuthorizationRequest request = new PaymentProviderClient.AuthorizationRequest(
                "pay-999", "order-999", "user-1", null, null, BigDecimal.valueOf(50000), "VND", "k", null);

        PaymentProviderClient.Authorization auth = client.authorize(request);

        assertNotNull(auth);
        assertEquals("pay-999", auth.transactionNo());
    }

    @Test
    void authorizeShouldUseEnLocaleWhenConfigured() {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.hashSecret()).thenReturn("SECRET");
        when(properties.payUrl()).thenReturn("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        when(properties.command()).thenReturn("pay");
        when(properties.currCode()).thenReturn("VND");
        when(properties.locale()).thenReturn("en");

        PaymentProviderClient.AuthorizationRequest request = new PaymentProviderClient.AuthorizationRequest(
                "pay-888", "order-888", "user-1", null, null, BigDecimal.valueOf(50000), "VND", "k", "http://ret");

        PaymentProviderClient.Authorization auth = client.authorize(request);
        assertNotNull(auth);
        assertTrue(auth.authUrl().contains("vnp_Locale=en"));
    }

    @Test
    void refundShouldReturnAcceptedWhenVnpayRespondsSuccessfully() throws Exception {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.apiUrl()).thenReturn("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");

        String successBody = "{\"vnp_ResponseCode\":\"00\",\"vnp_Message\":\"Approve Success\"}";
        HttpResponse<String> mockResponse = mockHttpResponse(200, successBody);
        HttpClient mockHttpClient = mockHttpClient(mockResponse);
        injectHttpClient(client, mockHttpClient);

        when(objectMapper.writeValueAsString(ArgumentMatchers.any())).thenReturn("{}");
        when(objectMapper.readValue(eq(successBody), ArgumentMatchers.<TypeReference<Map<String, Object>>>any()))
                .thenReturn(Map.of("vnp_ResponseCode", "00", "vnp_Message", "Approve Success"));

        PaymentProviderClient.Refund refund = client.refund(
                new PaymentProviderClient.RefundRequest(
                        "pay-1", "txn-001", BigDecimal.valueOf(100000), "VND", null, "key-1"));

        assertNotNull(refund);
        assertTrue(refund.accepted());
    }

    @Test
    void refundShouldReturnDeclinedWhenVnpayRespondsFailed() throws Exception {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.apiUrl()).thenReturn("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");

        String failBody = "{\"vnp_ResponseCode\":\"02\",\"vnp_Message\":\"Order already refunded\"}";
        HttpResponse<String> mockResponse = mockHttpResponse(200, failBody);
        HttpClient mockHttpClient = mockHttpClient(mockResponse);
        injectHttpClient(client, mockHttpClient);

        when(objectMapper.writeValueAsString(ArgumentMatchers.any())).thenReturn("{}");
        when(objectMapper.readValue(eq(failBody), ArgumentMatchers.<TypeReference<Map<String, Object>>>any()))
                .thenReturn(Map.of("vnp_ResponseCode", "02", "vnp_Message", "Order already refunded"));

        PaymentProviderClient.Refund refund = client.refund(
                new PaymentProviderClient.RefundRequest(
                        "pay-1", "txn-001", BigDecimal.valueOf(100000), "VND", "test", "key-1"));

        assertNotNull(refund);
        assertFalse(refund.accepted());
    }

    @Test
    void refundShouldReturnDeclinedWhenVnpayHttpNon200() throws Exception {
        when(properties.tmnCode()).thenReturn("TMN123");
        when(properties.hashSecret()).thenReturn("SECRET");
        when(properties.version()).thenReturn("2.1.0");
        when(properties.apiUrl()).thenReturn("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");

        HttpResponse<String> mockResponse = mockHttpResponse(500, "Internal Error");
        HttpClient mockHttpClient = mockHttpClient(mockResponse);
        injectHttpClient(client, mockHttpClient);

        when(objectMapper.writeValueAsString(ArgumentMatchers.any())).thenReturn("{}");

        PaymentProviderClient.Refund refund = client.refund(
                new PaymentProviderClient.RefundRequest(
                        "pay-1", "txn-001", BigDecimal.valueOf(100000), "VND", null, "key-1"));

        assertNotNull(refund);
        assertFalse(refund.accepted());
    }

    private static HttpResponse<String> mockHttpResponse(int statusCode, String body) {
        return new HttpResponse<>() {
            @Override
            public int statusCode() {
                return statusCode;
            }

            @Override
            public HttpRequest request() {
                return null;
            }

            @Override
            public Optional<HttpResponse<String>> previousResponse() {
                return Optional.empty();
            }

            @Override
            public HttpHeaders headers() {
                return HttpHeaders.of(Map.of(), (name, value) -> true);
            }

            @Override
            public String body() {
                return body;
            }

            @Override
            public Optional<SSLSession> sslSession() {
                return Optional.empty();
            }

            @Override
            public URI uri() {
                return URI.create("https://sandbox.vnpayment.vn");
            }

            @Override
            public HttpClient.Version version() {
                return HttpClient.Version.HTTP_1_1;
            }
        };
    }

    private static HttpClient mockHttpClient(HttpResponse<String> response) throws Exception {
        HttpClient httpClient = Mockito.mock(HttpClient.class);
        Mockito.when(httpClient.send(
                ArgumentMatchers.any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(response);
        return httpClient;
    }

    private static void injectHttpClient(VnpayPaymentProviderClient client, HttpClient httpClient)
            throws Exception {
        Field field = VnpayPaymentProviderClient.class.getDeclaredField("httpClient");
        field.setAccessible(true);
        field.set(client, httpClient);
    }
}
