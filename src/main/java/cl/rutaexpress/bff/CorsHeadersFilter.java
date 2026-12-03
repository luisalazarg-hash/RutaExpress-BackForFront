package cl.rutaexpress.bff;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

@Configuration
public class CorsHeadersFilter {
    private static final Logger log = LoggerFactory.getLogger(CorsHeadersFilter.class);

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    WebFilter corsHeaders(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        List<String> origins = List.of(allowedOrigins.split(","));
        return (exchange, chain) -> {
            String origin = exchange.getRequest().getHeaders().getOrigin();
            if (origin != null && origins.stream().map(String::trim).anyMatch(origin::equals)) {
                exchange.getResponse().beforeCommit(() -> {
                    var headers = exchange.getResponse().getHeaders();
                    headers.set("Access-Control-Allow-Origin", origin);
                    headers.set("Access-Control-Allow-Credentials", "true");
                    headers.set("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS");
                    headers.set("Access-Control-Allow-Headers", "*");
                    return Mono.empty();
                });
            }
            return chain.filter(exchange)
                    .then(Mono.defer(() -> {
                        var status = exchange.getResponse().getStatusCode();
                        if (status == null || !status.isError()) {
                            return Mono.empty();
                        }

                        Route route = exchange.getAttribute(
                                ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
                        String routeId = route == null ? "unmatched" : route.getId();

                        return exchange.getPrincipal()
                                .ofType(Authentication.class)
                                .map(authentication -> authentication.getAuthorities().toString())
                                .defaultIfEmpty("unavailable")
                                .doOnNext(authorities -> log.warn(
                                        "BFF response error: route={}, method={}, path={}, status={}, authorities={}",
                                        routeId,
                                        exchange.getRequest().getMethod(),
                                        exchange.getRequest().getPath().value(),
                                        status.value(),
                                        authorities))
                                .then();
                    }));
        };
    }
}