package com.cinescout.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Whether the schedule survives its own weather.
 *
 * <p>A climatology, not a forecast: what those weeks at those places are usually like. Useful in
 * pre-production, worthless the week before, and the response says so rather than leaving it to
 * be inferred.
 *
 * @param shootDays       how many days the schedule has
 * @param exteriorDays    how many of them the weather can stop
 * @param coveredDays     how many of those have a cover set, so a washout costs nothing
 * @param assumedExterior days counted as exterior only because the setting could not be read
 * @param contingencyDays weather days the schedule already allows
 * @param expectedLost    how many days you would expect to lose, on the record
 * @param overrunChance   the chance of needing more than the contingency allows
 * @param needForEighty   contingency days that would make it safe four times in five
 * @param needForNinety   and nineteen in twenty
 * @param distribution    the chance of losing exactly 0, 1, 2 ... days
 * @param riskiest        the days most likely to go, worst first
 * @param worthCovering   of those, the ones with no cover set yet
 * @param thinEvidence    days whose record is too short to put a figure on
 * @param attribution     where the weather record came from
 */
public record ScheduleRiskResponse(
        int shootDays,
        int exteriorDays,
        int coveredDays,
        int assumedExterior,
        int contingencyDays,
        double expectedLost,
        double overrunChance,
        int needForEighty,
        int needForNinety,
        List<Double> distribution,
        List<RiskDay> riskiest,
        List<RiskDay> worthCovering,
        List<RiskDay> thinEvidence,
        String summary,
        String attribution
) {

    /**
     * @param washoutPercent the share of comparable days in the record that were unworkable
     * @param low            the lower end of the interval around it
     * @param high           the upper end; a wide gap means a short record, not a volatile place
     * @param years          how many years the figure rests on
     * @param assumed        true when counted as exterior only because the setting could not be read
     */
    public record RiskDay(LocalDate date, String venue, String setting, boolean covered,
                          Double washoutPercent, Double low, Double high, int years,
                          boolean assumed, String why) {
    }
}
