package com.aionn.ucpcommerce.grpc;

import com.aionn.ucp.commerce.v1.AgentCredential;
import com.aionn.ucp.commerce.v1.AuthenticateAgentRequest;
import com.aionn.ucp.commerce.v1.AuthenticateBuyerRequest;
import com.aionn.ucp.commerce.v1.AuthenticatedUser;
import com.aionn.ucp.commerce.v1.ApplyCartVoucherRequest;
import com.aionn.ucp.commerce.v1.ApplyCartVouchersRequest;
import com.aionn.ucp.commerce.v1.CancelPendingPaymentsRequest;
import com.aionn.ucp.commerce.v1.CancelPendingPaymentsResponse;
import com.aionn.ucp.commerce.v1.CartSnapshot;
import com.aionn.ucp.commerce.v1.CatalogLookupResult;
import com.aionn.ucp.commerce.v1.CatalogProductView;
import com.aionn.ucp.commerce.v1.CatalogSearchRequest;
import com.aionn.ucp.commerce.v1.CatalogSearchResponse;
import com.aionn.ucp.commerce.v1.CheckoutQuote;
import com.aionn.ucp.commerce.v1.CheckoutQuoteRequest;
import com.aionn.ucp.commerce.v1.ClearCartRequest;
import com.aionn.ucp.commerce.v1.FindCartRequest;
import com.aionn.ucp.commerce.v1.FindCatalogRequest;
import com.aionn.ucp.commerce.v1.FindOrderRequest;
import com.aionn.ucp.commerce.v1.HasRoleRequest;
import com.aionn.ucp.commerce.v1.HasRoleResponse;
import com.aionn.ucp.commerce.v1.InitiateRedirectPaymentRequest;
import com.aionn.ucp.commerce.v1.InitiateSavedPaymentRequest;
import com.aionn.ucp.commerce.v1.ListSavedPaymentMethodsRequest;
import com.aionn.ucp.commerce.v1.ListSavedPaymentMethodsResponse;
import com.aionn.ucp.commerce.v1.ListUserVouchersRequest;
import com.aionn.ucp.commerce.v1.LookupCatalogRequest;
import com.aionn.ucp.commerce.v1.OrderSnapshot;
import com.aionn.ucp.commerce.v1.PaymentResult;
import com.aionn.ucp.commerce.v1.PlaceOrderRequest;
import com.aionn.ucp.commerce.v1.PlacedOrder;
import com.aionn.ucp.commerce.v1.ResolveAddressRequest;
import com.aionn.ucp.commerce.v1.ResolvePricingRequest;
import com.aionn.ucp.commerce.v1.ResolvePricingResponse;
import com.aionn.ucp.commerce.v1.ResolvedAddress;
import com.aionn.ucp.commerce.v1.SaveCartRequest;
import com.aionn.ucp.commerce.v1.SyncPaymentRequest;
import com.aionn.ucp.commerce.v1.UcpCommerceServiceGrpc;
import com.aionn.ucp.commerce.v1.VoucherPage;
import com.aionn.ucpcommerce.config.UcpInternalProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.protobuf.Descriptors;
import com.google.protobuf.Message;
import com.google.protobuf.MessageOrBuilder;
import com.google.protobuf.util.JsonFormat;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;

/**
 * Typed gRPC boundary for UCP -> commerce calls. The adapter maps proto
 * messages to the existing internal HTTP BFF endpoints so modulith and
 * microservices keep identical business, security and error semantics.
 */
@Slf4j
public class UcpCommerceGrpcService extends UcpCommerceServiceGrpc.UcpCommerceServiceImplBase {

    private static final Metadata.Key<String> HTTP_STATUS =
            Metadata.Key.of("http-status", Metadata.ASCII_STRING_MARSHALLER);

    private final UcpCommerceGrpcProperties grpcProperties;
    private final UcpInternalProperties internalProperties;
    private final Environment environment;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JsonFormat.Parser protoParser = JsonFormat.parser().ignoringUnknownFields();
    private final JsonFormat.Printer protoPrinter = JsonFormat.printer().omittingInsignificantWhitespace();

    public UcpCommerceGrpcService(
            UcpCommerceGrpcProperties grpcProperties,
            UcpInternalProperties internalProperties,
            Environment environment) {
        this.grpcProperties = grpcProperties;
        this.internalProperties = internalProperties;
        this.environment = environment;
    }

    @Override
    public void searchCatalog(CatalogSearchRequest request, StreamObserver<CatalogSearchResponse> responseObserver) {
        respond(responseObserver, () -> {
            String json = proxyBody(HttpMethod.POST, "/internal/ucp/catalog/search", bodyJson(request), null, null);
            return parseResponse(wrap("products", json, "[]"), CatalogSearchResponse.newBuilder()).build();
        });
    }

    @Override
    public void findCatalog(FindCatalogRequest request, StreamObserver<CatalogProductView> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET, "/internal/ucp/catalog/" + pathSegment(request.getId()), null, null, null),
                CatalogProductView.newBuilder()).build());
    }

    @Override
    public void lookupCatalog(LookupCatalogRequest request, StreamObserver<CatalogLookupResult> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/catalog/lookup", jsonArray(request.getIdsList()), null, null),
                CatalogLookupResult.newBuilder()).build());
    }

    @Override
    public void resolvePricing(ResolvePricingRequest request, StreamObserver<ResolvePricingResponse> responseObserver) {
        respond(responseObserver, () -> {
            String json = proxyBody(HttpMethod.POST, "/internal/ucp/pricing/resolve",
                    jsonArray(request.getSkuIdsList()), null, null);
            return parseResponse(wrap("pricing", json, "{}"), ResolvePricingResponse.newBuilder()).build();
        });
    }

    @Override
    public void findCart(FindCartRequest request, StreamObserver<CartSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET, "/internal/ucp/carts/" + pathSegment(request.getCartId()), null, null, null),
                CartSnapshot.newBuilder()).build());
    }

    @Override
    public void saveCart(SaveCartRequest request, StreamObserver<CartSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/carts/" + pathSegment(request.getCartId()),
                        bodyJson(request, "cartId"), null, null),
                CartSnapshot.newBuilder()).build());
    }

    @Override
    public void applyCartVoucher(ApplyCartVoucherRequest request, StreamObserver<CartSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST,
                        "/internal/ucp/carts/" + pathSegment(request.getCartId()) + "/voucher",
                        bodyJson(request, "cartId"), null, null),
                CartSnapshot.newBuilder()).build());
    }

    @Override
    public void applyCartVouchers(ApplyCartVouchersRequest request, StreamObserver<CartSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST,
                        "/internal/ucp/carts/" + pathSegment(request.getCartId()) + "/vouchers",
                        bodyJson(request, "cartId"), null, null),
                CartSnapshot.newBuilder()).build());
    }

    @Override
    public void clearCart(ClearCartRequest request, StreamObserver<CartSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.DELETE,
                        url("/internal/ucp/carts/" + pathSegment(request.getCartId()), "userId", request.getUserId()),
                        null, null, null),
                CartSnapshot.newBuilder()).build());
    }

    @Override
    public void quoteCheckout(CheckoutQuoteRequest request, StreamObserver<CheckoutQuote> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/checkout/quote", bodyJson(request), null, null),
                CheckoutQuote.newBuilder()).build());
    }

    @Override
    public void placeOrder(PlaceOrderRequest request, StreamObserver<PlacedOrder> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/orders/headless", bodyJson(request), null, null),
                PlacedOrder.newBuilder()).build());
    }

    @Override
    public void initiateSavedPayment(InitiateSavedPaymentRequest request,
            StreamObserver<PaymentResult> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/payments/initiate-saved", bodyJson(request), null, null),
                PaymentResult.newBuilder()).build());
    }

    @Override
    public void listSavedPaymentMethods(ListSavedPaymentMethodsRequest request,
            StreamObserver<ListSavedPaymentMethodsResponse> responseObserver) {
        respond(responseObserver, () -> {
            String json = proxyBody(HttpMethod.GET,
                    "/internal/ucp/users/" + pathSegment(request.getUserId()) + "/payment-methods", null, null, null);
            return parseResponse(wrap("paymentMethods", json, "[]"),
                    ListSavedPaymentMethodsResponse.newBuilder()).build();
        });
    }

    @Override
    public void listUserVouchers(ListUserVouchersRequest request, StreamObserver<VoucherPage> responseObserver) {
        respond(responseObserver, () -> {
            StringBuilder path = new StringBuilder("/internal/ucp/users/")
                    .append(pathSegment(request.getUserId()))
                    .append("/vouchers?page=").append(request.getPage())
                    .append("&limit=").append(request.getLimit());
            for (String status : request.getStatusesList()) {
                path.append("&status=").append(encode(status));
            }
            return parseResponse(proxyBody(HttpMethod.GET, path.toString(), null, null, null),
                    VoucherPage.newBuilder()).build();
        });
    }

    @Override
    public void initiateRedirectPayment(InitiateRedirectPaymentRequest request,
            StreamObserver<PaymentResult> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/payments/initiate-redirect", bodyJson(request), null, null),
                PaymentResult.newBuilder()).build());
    }

    @Override
    public void syncPayment(SyncPaymentRequest request, StreamObserver<PaymentResult> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST,
                        url("/internal/ucp/payments/" + pathSegment(request.getPaymentId()) + "/sync",
                                "userId", request.getUserId()),
                        null, null, null),
                PaymentResult.newBuilder()).build());
    }

    @Override
    public void cancelPendingPayments(CancelPendingPaymentsRequest request,
            StreamObserver<CancelPendingPaymentsResponse> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/payments/cancel-pending", bodyJson(request), null, null),
                CancelPendingPaymentsResponse.newBuilder()).build());
    }

    @Override
    public void findOrder(FindOrderRequest request, StreamObserver<OrderSnapshot> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET, "/internal/ucp/orders/" + pathSegment(request.getOrderId()), null, null, null),
                OrderSnapshot.newBuilder()).build());
    }

    @Override
    public void resolveAddress(ResolveAddressRequest request, StreamObserver<ResolvedAddress> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET,
                        url("/internal/ucp/address/resolve",
                                "countryCode", request.getCountryCode(),
                                "province", request.getProvince(),
                                "locality", request.getLocality()),
                        null, null, null),
                ResolvedAddress.newBuilder()).build());
    }

    @Override
    public void authenticateAgent(AuthenticateAgentRequest request, StreamObserver<AgentCredential> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.POST, "/internal/ucp/agents/authenticate", null, null, request.getApiKey()),
                AgentCredential.newBuilder()).build());
    }

    @Override
    public void hasRole(HasRoleRequest request, StreamObserver<HasRoleResponse> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET,
                        "/internal/ucp/users/" + pathSegment(request.getUserId())
                                + "/roles/" + pathSegment(request.getRole()),
                        null, null, null),
                HasRoleResponse.newBuilder()).build());
    }

    @Override
    public void authenticateBuyer(AuthenticateBuyerRequest request,
            StreamObserver<AuthenticatedUser> responseObserver) {
        respond(responseObserver, () -> parseResponse(
                proxyBody(HttpMethod.GET, "/internal/ucp/auth/me", null, request.getAuthorization(), null),
                AuthenticatedUser.newBuilder()).build());
    }

    private <T extends Message> void respond(StreamObserver<T> observer, Supplier<T> action) {
        try {
            observer.onNext(action.get());
            observer.onCompleted();
        } catch (StatusRuntimeException ex) {
            observer.onError(ex);
        } catch (RuntimeException ex) {
            log.error("Unexpected UCP commerce gRPC error", ex);
            observer.onError(Status.INTERNAL.withDescription("Unexpected commerce gRPC error").asRuntimeException());
        }
    }

    private String proxyBody(HttpMethod method, String path, String bodyJson, String authorization, String apiKey) {
        RestClient.RequestBodySpec spec = RestClient.builder()
                .requestFactory(requestFactory())
                .build()
                .method(method)
                .uri(targetUri(path))
                .headers(headers -> {
                    headers.set("X-Internal-Token", internalProperties.getToken());
                    headers.set("Accept", MediaType.APPLICATION_JSON_VALUE);
                    if (authorization != null && !authorization.isBlank()) {
                        headers.set("Authorization", authorization);
                    }
                    if (apiKey != null && !apiKey.isBlank()) {
                        headers.set("X-UCP-Api-Key", apiKey);
                    }
                    if (bodyJson != null) {
                        headers.setContentType(MediaType.APPLICATION_JSON);
                    }
                });
        if (bodyJson != null) {
            spec.body(bodyJson);
        }
        try {
            ResponseEntity<String> response = spec.retrieve().toEntity(String.class);
            return response.getBody();
        } catch (RestClientResponseException ex) {
            throw httpError(ex.getStatusCode().value(), ex.getResponseBodyAsString());
        } catch (ResourceAccessException ex) {
            throw Status.UNAVAILABLE.withDescription("Commerce HTTP boundary unavailable").asRuntimeException();
        }
    }

    private SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(grpcProperties.getConnectTimeoutMs());
        factory.setReadTimeout(grpcProperties.getReadTimeoutMs());
        return factory;
    }

    private URI targetUri(String path) {
        String base = resolveBaseUrl();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + path);
    }

    private String resolveBaseUrl() {
        if (grpcProperties.getHttpBaseUrl() != null && !grpcProperties.getHttpBaseUrl().isBlank()) {
            return grpcProperties.getHttpBaseUrl();
        }
        String port = environment.getProperty("local.server.port");
        if (port == null || port.isBlank() || "0".equals(port)) {
            port = environment.getProperty("server.port", "8080");
        }
        return "http://127.0.0.1:" + port;
    }

    private <B extends Message.Builder> B parseResponse(String json, B builder) {
        try {
            protoParser.merge(json == null || json.isBlank() ? "{}" : json, builder);
            return builder;
        } catch (IOException ex) {
            throw Status.INTERNAL.withDescription("Invalid JSON response from commerce HTTP boundary")
                    .asRuntimeException();
        }
    }

    private String bodyJson(MessageOrBuilder message, String... excludedFields) {
        try {
            String json = protoPrinter.print(message);
            JsonNode parsed = objectMapper.readTree(json);
            if (parsed instanceof ObjectNode objectNode) {
                ensurePrimitiveDefaults(objectNode, ((Message) message).getDescriptorForType());
                for (String field : excludedFields) {
                    objectNode.remove(field);
                }
                return objectMapper.writeValueAsString(objectNode);
            }
            return json;
        } catch (IOException ex) {
            throw Status.INTERNAL.withDescription("Failed to serialize gRPC request body").asRuntimeException();
        }
    }

    private void ensurePrimitiveDefaults(ObjectNode node, Descriptors.Descriptor descriptor) {
        for (Descriptors.FieldDescriptor field : descriptor.getFields()) {
            String jsonName = field.getJsonName();
            if (field.isMapField()) {
                continue;
            }
            if (field.isRepeated()) {
                JsonNode array = node.get(jsonName);
                if (array != null && array.isArray() && field.getJavaType() == Descriptors.FieldDescriptor.JavaType.MESSAGE) {
                    for (JsonNode item : array) {
                        if (item instanceof ObjectNode itemObject) {
                            ensurePrimitiveDefaults(itemObject, field.getMessageType());
                        }
                    }
                }
                continue;
            }
            if (field.getJavaType() == Descriptors.FieldDescriptor.JavaType.MESSAGE) {
                JsonNode nested = node.get(jsonName);
                if (nested instanceof ObjectNode nestedObject) {
                    ensurePrimitiveDefaults(nestedObject, field.getMessageType());
                }
                continue;
            }
            if (field.hasPresence() || node.has(jsonName)) {
                continue;
            }
            switch (field.getJavaType()) {
                case INT, LONG -> node.put(jsonName, 0);
                case FLOAT, DOUBLE -> node.put(jsonName, 0.0);
                case BOOLEAN -> node.put(jsonName, false);
                default -> {
                }
            }
        }
    }

    private String jsonArray(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (IOException ex) {
            throw Status.INTERNAL.withDescription("Failed to serialize gRPC list payload").asRuntimeException();
        }
    }

    private static String wrap(String field, String json, String fallback) {
        return "{\"" + field + "\":" + (json == null || json.isBlank() ? fallback : json) + "}";
    }

    private static StatusRuntimeException httpError(int httpStatus, String body) {
        Metadata trailers = new Metadata();
        trailers.put(HTTP_STATUS, Integer.toString(httpStatus));
        Status.Code code = switch (httpStatus) {
            case 400 -> Status.Code.INVALID_ARGUMENT;
            case 401 -> Status.Code.UNAUTHENTICATED;
            case 403 -> Status.Code.PERMISSION_DENIED;
            case 404 -> Status.Code.NOT_FOUND;
            case 408, 504 -> Status.Code.DEADLINE_EXCEEDED;
            case 409 -> Status.Code.ALREADY_EXISTS;
            case 429 -> Status.Code.RESOURCE_EXHAUSTED;
            case 503 -> Status.Code.UNAVAILABLE;
            default -> httpStatus >= 500 ? Status.Code.INTERNAL : Status.Code.UNKNOWN;
        };
        String description = body == null || body.isBlank() ? "HTTP " + httpStatus
                : body.substring(0, Math.min(body.length(), 512));
        return Status.fromCode(code).withDescription(description).asRuntimeException(trailers);
    }

    private static String url(String path, String... queryPairs) {
        StringBuilder builder = new StringBuilder(path);
        char separator = '?';
        for (int i = 0; i + 1 < queryPairs.length; i += 2) {
            builder.append(separator).append(encode(queryPairs[i])).append('=').append(encode(queryPairs[i + 1]));
            separator = '&';
        }
        return builder.toString();
    }

    private static String pathSegment(String value) {
        return encode(value);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
