package com.cinescout.dto;

import com.cinescout.logistics.shootorder.ShootPlan.Fixed;
import com.cinescout.logistics.shootorder.ShootPlan.Status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The order to shoot in that leaves the cast waiting least, beside the order the schedule has now.
 *
 * @param measure         what the costs count: money once everybody who could be kept waiting has a day rate, days until then
 * @param costNow         what the cast are paid to wait (or how many days they wait) as scheduled
 * @param costThen        the same in the proposed order; null when there is none
 * @param floor           what no order that keeps the rules can go below
 * @param costApart       the cheapest there is if the unit may leave a venue and come back; null when that was not asked, has
 *                        no answer either, or is not known
 * @param brokenNow       the rules today's order breaks, in plain English
 * @param days            every shoot day, with the day whose work the proposal puts on it
 * @param moves           what to send back to take the proposal; empty when nothing should move
 * @param daysWithoutTimes shoot days with no call or wrap, so the rest around them was not checked
 */
public record ShootOrderResponse(
        Status status,
        Measure measure,
        String currency,
        BigDecimal costNow,
        BigDecimal costThen,
        BigDecimal floor,
        BigDecimal costApart,
        List<String> brokenNow,
        List<Day> days,
        List<Person> cast,
        List<MoveScenesRequest.Move> moves,
        int daysWithoutTimes
) {

    public enum Measure { MONEY, DAYS }

    /** @param fixed why the day's work was left where it is; null when it was free to move */
    public record Day(LocalDate date, List<SceneOnDay> scenes, List<String> cast, LocalDate takesFrom, Fixed fixed) {
    }

    public record SceneOnDay(UUID id, Integer sceneNumber, String title) {
    }

    /** @param mayWait false for somebody with a single day, whom no order can keep waiting */
    public record Person(String name, BigDecimal dayRate, LocalDate availableFrom, LocalDate availableUntil, int works,
                         long waitsNow, long waitsThen, boolean mayWait) {
    }
}
