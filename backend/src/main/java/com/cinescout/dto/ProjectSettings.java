package com.cinescout.dto;

import com.cinescout.domain.Project;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A project's working settings, read by the whole crew and set by editors and the owner (PUT, full replacement).
 *
 * @param followUpDays       how many days a sent outreach email may go unanswered before it is flagged for a follow-up
 * @param rainAlertPercent   the chance of rain on a shoot day from which the weather watch raises an alert; null in a PUT
 *                           keeps the current value
 * @param windAlertKmh       the wind speed on a shoot day from which the weather watch raises an alert; null in a PUT keeps
 *                           the current value
 * @param aerialAircraft     what the aerial unit flies, for the report to name it; optional
 * @param aerialInFlightKmh  the aircraft's published in-flight wind limit, km/h
 * @param aerialTakeoffKmh   its published limit for taking off and landing, km/h
 * @param aerialHeightM      the height above ground aerial shots are flown at, metres, at most 180 (the highest level
 *                           the forecast reports wind at). The three aerial figures stand or fall together: all three
 *                           set describes an aerial unit, all three null says the production flies none.
 */
public record ProjectSettings(
        @NotNull @Min(1) @Max(60) Integer followUpDays,
        @Min(1) @Max(100) Integer rainAlertPercent,
        @Min(5) @Max(200) Integer windAlertKmh,
        @Size(max = 120) String aerialAircraft,
        @Min(5) @Max(200) Integer aerialInFlightKmh,
        @Min(5) @Max(200) Integer aerialTakeoffKmh,
        @Min(1) @Max(180) Integer aerialHeightM
) {

    public static ProjectSettings from(Project project) {
        return new ProjectSettings(project.getFollowUpDays(), project.getRainAlertPercent(), project.getWindAlertKmh(),
                project.getAerialAircraft(), project.getAerialInFlightKmh(), project.getAerialTakeoffKmh(),
                project.getAerialHeightM());
    }

    /** Whether this describes an aerial unit at all. */
    @JsonIgnore
    public boolean hasAerialUnit() {
        return aerialInFlightKmh != null && aerialTakeoffKmh != null && aerialHeightM != null;
    }

    @JsonIgnore
    @AssertTrue(message = "describe the aerial unit fully (in-flight limit, take-off limit and height) or leave all three out")
    public boolean isAerialComplete() {
        boolean none = aerialInFlightKmh == null && aerialTakeoffKmh == null && aerialHeightM == null;
        return none || hasAerialUnit();
    }

    @JsonIgnore
    @AssertTrue(message = "the take-off wind limit cannot be above the in-flight limit")
    public boolean isTakeoffLimitSane() {
        return !hasAerialUnit() || aerialTakeoffKmh <= aerialInFlightKmh;
    }
}
