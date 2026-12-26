package com.cinescout.logistics;

import com.cinescout.logistics.aerial.WindAtHeightClient;
import com.cinescout.logistics.geocoding.Geocoder;
import com.cinescout.logistics.places.PlacesClient;
import com.cinescout.logistics.shadow.BuildingsClient;
import com.cinescout.logistics.weather.WeatherClient;
import com.cinescout.persistence.BlockingTransactions;
import com.cinescout.repository.LocationRepository;
import com.cinescout.resilience.GuardFactory;
import com.cinescout.service.ProjectAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires the logistics module. Its providers need no keys, so unlike scouting and outreach it is always on. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LogisticsProperties.class)
class LogisticsConfig {

    @Bean
    LogisticsService logisticsService(WeatherClient weather, WindAtHeightClient windAtHeight, PlacesClient places,
                                      BuildingsClient buildings, Geocoder geocoder, GuardFactory guards,
                                      LocationRepository locations, ProjectAccess access, BlockingTransactions db, ObjectMapper mapper,
                                      LogisticsProperties props) {
        return new LogisticsService(weather, windAtHeight, places, buildings, geocoder, guards, locations, access, db, mapper, props,
                Clock.systemUTC());
    }
}
