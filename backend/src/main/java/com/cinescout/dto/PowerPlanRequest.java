package com.cinescout.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Objects;

/**
 * Asks whether a venue's supply carries a lighting load. Nothing is stored: the supply is whatever the recce
 * recorded (or whatever the user types over it) and the load list belongs to the page, not the database.
 *
 * @param volts        nominal supply voltage, 100-250 (230 in the UK, 120 in North America)
 * @param circuitAmps  the rating of one circuit's breaker
 * @param circuitCount how many of those circuits the production may use; 0 means none were recorded
 * @param loads        what is going to be plugged in
 */
public record PowerPlanRequest(
        @NotNull @Min(100) @Max(250) Integer volts,
        @NotNull @Min(1) @Max(400) Integer circuitAmps,
        @NotNull @Min(0) @Max(200) Integer circuitCount,
        @Valid @NotNull @Size(max = 100) List<Load> loads
) {

    public PowerPlanRequest {
        // Jackson builds this before validation runs, so a body with a null in the list must not blow up here.
        loads = loads == null ? List.of() : loads.stream().filter(Objects::nonNull).toList();
    }

    /**
     * @param watts      what one of them draws, up to 100 kW
     * @param quantity   how many
     * @param continuous whether it runs for three hours or more; defaults to true, because a lighting
     *                   setup on a shoot day usually does and that is the cautious assumption
     */
    public record Load(
            @NotBlank @Size(max = 80) String name,
            @NotNull @Min(1) @Max(100_000) Integer watts,
            @NotNull @Min(1) @Max(500) Integer quantity,
            Boolean continuous
    ) {

        public Load {
            if (continuous == null) {
                continuous = true;
            }
        }
    }
}
