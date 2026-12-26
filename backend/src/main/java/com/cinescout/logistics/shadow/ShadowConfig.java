package com.cinescout.logistics.shadow;

import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.LogisticsProperties;
import com.cinescout.logistics.ProviderHttp;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;

/** Wires the buildings lookup. With the section turned off, a client that fetches nothing takes its place. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OverpassShadowProperties.class)
class ShadowConfig {

    @Bean
    BuildingsClient buildingsClient(WebClient.Builder builder, OverpassShadowProperties props, LogisticsProperties logistics) {
        if (!props.enabled()) {
            return new NoBuildings(props.radius());
        }
        return new OverpassBuildingsClient(
                ProviderHttp.webClient(builder, props.baseUrl(), props.timeout(), logistics.userAgent()), props);
    }

    /** Used when the shadow section is turned off: no query is made and nothing shades anything. */
    record NoBuildings(int radiusMeters) implements BuildingsClient {

        @Override
        public Mono<List<Building>> around(GeoPoint point) {
            return Mono.just(List.of());
        }

        @Override
        public String attribution() {
            return "";
        }
    }
}
