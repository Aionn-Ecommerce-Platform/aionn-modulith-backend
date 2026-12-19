package com.aionn.ucpcommerce.grpc;

import com.aionn.ucpcommerce.config.UcpInternalProperties;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.net.InetSocketAddress;

@Configuration
@EnableConfigurationProperties(UcpCommerceGrpcProperties.class)
public class UcpCommerceGrpcServerConfiguration {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnProperty(prefix = "ucp.grpc", name = "enabled", havingValue = "true")
    public Server ucpCommerceGrpcServer(
            UcpCommerceGrpcProperties grpcProperties,
            UcpInternalProperties internalProperties,
            UcpCommerceGrpcInterceptor interceptor,
            Environment environment) throws IOException {
        UcpCommerceGrpcService service = new UcpCommerceGrpcService(grpcProperties, internalProperties, environment);
        Server server = NettyServerBuilder
                .forAddress(new InetSocketAddress(grpcProperties.getBindAddress(), grpcProperties.getPort()))
                .maxInboundMessageSize(grpcProperties.getMaxInboundMessageSizeBytes())
                .addService(ServerInterceptors.intercept(service, interceptor))
                .build()
                .start();
        return server;
    }
}
