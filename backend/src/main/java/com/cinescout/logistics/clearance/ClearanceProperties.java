package com.cinescout.logistics.clearance;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings for the vehicle-clearance check, bound from {@code cinescout.logistics.clearance.*}.
 *
 * @param corridor      how far either side of the route to look, in metres. Wide enough to catch a
 *                      restriction whose node sits a little off the simplified route line, narrow
 *                      enough not to pick up the low bridge on the next street
 * @param maxRoutePoints the most route points to send Overpass in one query. A long drive is thinned
 *                      first: the corridor is wider than the error thinning introduces
 * @param heightMetres  the tallest vehicle to check when the production has not said
 * @param weightTonnes  the heaviest vehicle to check when the production has not said
 */
@Validated
@ConfigurationProperties("cinescout.logistics.clearance")
public record ClearanceProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("25") @Min(5) @Max(200) int corridor,
        @DefaultValue("300") @Min(2) @Max(2000) int maxRoutePoints,
        @DefaultValue("4.0") @Min(1) @Max(7) double heightMetres,
        @DefaultValue("7.5") @Min(1) @Max(50) double weightTonnes,
        @DefaultValue("25") @Min(5) @Max(180) int serverTimeoutSeconds,
        @DefaultValue("30s") @NotNull Duration timeout,
        @DefaultValue("https://overpass-api.de") @NotBlank String baseUrl
) {
}
