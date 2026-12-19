package com.aionn.ucpcommerce.grpc;

import com.aionn.ucp.commerce.v1.AuthenticateBuyerRequest;
import com.aionn.ucp.commerce.v1.AuthenticatedUser;
import com.aionn.ucp.commerce.v1.CatalogSearchRequest;
import com.aionn.ucp.commerce.v1.CatalogSearchResponse;
import com.aionn.ucp.commerce.v1.FindCatalogRequest;
import com.aionn.ucp.commerce.v1.HasRoleRequest;
import com.aionn.ucp.commerce.v1.ResolveAddressRequest;
import com.aionn.ucp.commerce.v1.ResolvedAddress;
import com.aionn.ucp.commerce.v1.UcpCommerceServiceGrpc;
import com.aionn.ucpcommerce.config.UcpInternalProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.MetadataUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UcpCommerceGrpcServerTest {

    private static final Metadata.Key<String> INTERNAL_TOKEN =
            Metadata.Key.of("x-internal-token", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> HTTP_STATUS =
            Metadata.Key.of("http-status", Metadata.ASCII_STRING_MARSHALLER);

    private HttpServer httpServer;
    private Server grpcServer;
    private ManagedChannel channel;

    @AfterEach
    void tearDown() {
        if (channel != null) {
            channel.shutdownNow();
        }
        if (grpcServer != null) {
            grpcServer.shutdownNow();
        }
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    void proxiesCatalogSearchAndForwardsInternalToken() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> token = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        start(http -> {
            path.set(http.getRequestMethod() + " " + http.getRequestURI().getPath());
            token.set(http.getRequestHeaders().getFirst("X-Internal-Token"));
            requestBody.set(new String(http.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(http, 200, "[{\"productId\":\"p1\",\"name\":\"Shirt\"}]");
        });
        UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub = stub("server-token");

        CatalogSearchResponse response = stub.searchCatalog(
                CatalogSearchRequest.newBuilder().setQuery("shirt").build());

        assertThat(response.getProductsCount()).isEqualTo(1);
        assertThat(response.getProducts(0).getProductId()).isEqualTo("p1");
        assertThat(path.get()).isEqualTo("POST /internal/ucp/catalog/search");
        assertThat(token.get()).isEqualTo("server-token");
        assertThat(requestBody.get()).isEqualTo("{\"query\":\"shirt\",\"limit\":0,\"offset\":0}");
    }

    @Test
    void mapsBackendNotFoundToGrpcStatusWithHttpTrailer() throws Exception {
        start(http -> respond(http, 404, "missing"));
        UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub = stub("server-token");

        assertThatThrownBy(() -> stub.findCatalog(FindCatalogRequest.newBuilder().setId("missing").build()))
                .isInstanceOfSatisfying(StatusRuntimeException.class, ex -> {
                    assertThat(ex.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
                    assertThat(ex.getTrailers().get(HTTP_STATUS)).isEqualTo("404");
                });
    }

    @Test
    void rejectsInvalidInternalTokenWithHttp401Trailer() throws Exception {
        start(http -> respond(http, 200, "{}"));
        UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub = stub("wrong-token");

        assertThatThrownBy(() -> stub.hasRole(
                HasRoleRequest.newBuilder().setUserId("u1").setRole("ADMIN").build()))
                .isInstanceOfSatisfying(StatusRuntimeException.class, ex -> {
                    assertThat(ex.getStatus().getCode()).isEqualTo(Status.Code.UNAUTHENTICATED);
                    assertThat(ex.getTrailers().get(HTTP_STATUS)).isEqualTo("401");
                });
    }

    @Test
    void forwardsBuyerAuthorizationFieldToHttpBoundary() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        start(http -> {
            authorization.set(http.getRequestHeaders().getFirst("Authorization"));
            respond(http, 200, "{\"userId\":\"buyer-1\",\"roles\":[\"BUYER\"]}");
        });
        UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub = stub("server-token");

        AuthenticatedUser response = stub.authenticateBuyer(
                AuthenticateBuyerRequest.newBuilder().setAuthorization("Bearer token-1").build());

        assertThat(response.getUserId()).isEqualTo("buyer-1");
        assertThat(response.getRolesList()).containsExactly("BUYER");
        assertThat(authorization.get()).isEqualTo("Bearer token-1");
    }

    @Test
    void resolvesAddressQueryValuesExactlyOnce() throws Exception {
        AtomicReference<String> rawQuery = new AtomicReference<>();
        start(http -> {
            rawQuery.set(http.getRequestURI().getRawQuery());
            respond(http, 200, "{\"provinceCode\":\"HCM\",\"provinceName\":\"Ho Chi Minh\"}");
        });
        UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub = stub("server-token");

        ResolvedAddress response = stub.resolveAddress(ResolveAddressRequest.newBuilder()
                .setCountryCode("VN")
                .setProvince("Ho Chi Minh")
                .setLocality("Phuong 1")
                .build());

        assertThat(response.getProvinceName()).isEqualTo("Ho Chi Minh");
        assertThat(rawQuery.get()).contains("province=Ho%20Chi%20Minh");
        assertThat(rawQuery.get()).contains("locality=Phuong%201");
        assertThat(rawQuery.get()).doesNotContain("%25");
    }

    private void start(ThrowingHttpHandler handler) throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } catch (Exception ex) {
                respond(exchange, 500, ex.getMessage() == null ? "error" : ex.getMessage());
            }
        });
        httpServer.start();

        UcpCommerceGrpcProperties grpcProperties = new UcpCommerceGrpcProperties();
        grpcProperties.setHttpBaseUrl("http://127.0.0.1:" + httpServer.getAddress().getPort());
        UcpInternalProperties internalProperties = new UcpInternalProperties();
        internalProperties.setToken("server-token");
        UcpCommerceGrpcService service = new UcpCommerceGrpcService(
                grpcProperties, internalProperties, new MockEnvironment());
        grpcServer = NettyServerBuilder.forPort(0)
                .addService(ServerInterceptors.intercept(
                        service, new UcpCommerceGrpcInterceptor(internalProperties)))
                .build()
                .start();
        channel = ManagedChannelBuilder.forTarget("127.0.0.1:" + grpcServer.getPort()).usePlaintext().build();
    }

    private UcpCommerceServiceGrpc.UcpCommerceServiceBlockingStub stub(String token) {
        Metadata headers = new Metadata();
        headers.put(INTERNAL_TOKEN, token);
        return UcpCommerceServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    @FunctionalInterface
    private interface ThrowingHttpHandler {
        void handle(HttpExchange exchange) throws Exception;
    }
}
