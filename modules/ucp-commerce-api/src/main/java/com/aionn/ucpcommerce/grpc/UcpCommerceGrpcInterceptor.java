package com.aionn.ucpcommerce.grpc;

import com.aionn.ucpcommerce.config.UcpInternalProperties;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class UcpCommerceGrpcInterceptor implements ServerInterceptor {

    private static final Metadata.Key<String> INTERNAL_TOKEN =
            Metadata.Key.of("x-internal-token", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> HTTP_STATUS =
            Metadata.Key.of("http-status", Metadata.ASCII_STRING_MARSHALLER);

    private final UcpInternalProperties properties;

    public UcpCommerceGrpcInterceptor(UcpInternalProperties properties) {
        this.properties = properties;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {
        String expected = properties.getToken();
        String actual = headers.get(INTERNAL_TOKEN);
        if (expected == null || expected.isBlank() || actual == null
                || !constantTimeEquals(expected, actual)) {
            Metadata trailers = new Metadata();
            trailers.put(HTTP_STATUS, "401");
            call.close(Status.UNAUTHENTICATED.withDescription("Invalid internal gRPC token"), trailers);
            return new ServerCall.Listener<>() {
            };
        }
        return next.startCall(call, headers);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
