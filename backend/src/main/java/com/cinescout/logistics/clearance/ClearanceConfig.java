package com.cinescout.logistics.clearance;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsProperties;
import com.cinescout.logistics.ProviderHttp;
import com.cinescout.logistics.clearance.ClearanceCheck.Restriction;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;

/** Wires the restrictions lookup. Turned off, a client that finds nothing takes its place. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClearanceProperties.class)
class ClearanceConfig {

    @Bean
    RestrictionsClient restrictionsClient(WebClient.Builder builder, ClearanceProperties props, LogisticsProperties logistics) {
        if (!props.enabled()) {
            return new NoRestrictions();
        }
        return new OverpassRestrictionsClient(
                ProviderHttp.webClient(builder, props.baseUrl(), props.timeout(), logistics.userAgent()), props);
    }

    /**
     * Used when the check is turned off. It finds nothing, which the check reports as "nobody has
     * surveyed this", not as a clear road — the same wording as a genuinely empty answer.
     */
    static final class NoRestrictions implements RestrictionsClient {

        @Override
        public Mono<List<Restriction>> along(List<GeoPoint> route) {
            return Mono.just(List.of());
        }

        @Override
        public String attribution() {
            return "";
        }
    }
}
