package com.cinescout.logistics.shadow;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings for the buildings query, bound from {@code cinescout.logistics.shadow.*}.
 *
 * <p>The radius decides what can shade the venue. A building shades a spot d metres away while the sun is
 * below atan(height / d): at 200 metres that needs a 35 metre tower to matter at 10 degrees, and almost
 * nothing matters further out, so the default keeps the query small.
 *
 * @param enabled              false turns the section off, which also stops the second Overpass query
 * @param radius               how far around the venue to fetch buildings, in metres
 * @param serverTimeoutSeconds how long Overpass may run the query
 * @param timeout              whole-call budget; a little longer than the server's
 * @param retryPause           how long to wait before the one retry after a query is turned away at once
 */
@Validated
@ConfigurationProperties("cinescout.logistics.shadow")
public record OverpassShadowProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("200") @Min(50) @Max(1000) int radius,
        @DefaultValue("25") @Min(5) @Max(180) int serverTimeoutSeconds,
        @DefaultValue("30s") @NotNull Duration timeout,
        @DefaultValue("2s") @NotNull Duration retryPause,
        @DefaultValue("https://overpass-api.de") @NotBlank String baseUrl
) {
}
