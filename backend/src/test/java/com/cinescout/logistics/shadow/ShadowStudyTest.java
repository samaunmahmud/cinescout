package com.cinescout.logistics.shadow;

import com.cinescout.logistics.solar.SceneLight;
import com.cinescout.logistics.solar.SolarCalculator;
import com.cinescout.logistics.solar.SolarDay;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static com.cinescout.logistics.shadow.Buildings.SPOT;
import static com.cinescout.logistics.shadow.Buildings.square;
import static org.assertj.core.api.Assertions.assertThat;

/** A day in a London street, where the winter sun never climbs above the terrace opposite. */
class ShadowStudyTest {

    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private static final LocalDate MIDWINTER = LocalDate.of(2026, 12, 24);
    private static final LocalDate MIDSUMMER = LocalDate.of(2026, 6, 21);
    /** A 30 m terrace across the street to the south, and a lower block to the east. */
    private static final List<Building> STREET =
            List.of(square("Hanover House", 0, -20, 40, 30), square("the yard block", 28, 0, 16, 15));

    private static SolarDay sun(LocalDate date) {
        return SolarCalculator.day(date, SPOT, LONDON, SceneLight.DAY, LocalTime.of(9, 0), LocalTime.of(16, 0));
    }

    private static ShadowDay study(LocalDate date, List<Building> buildings) {
        return ShadowStudy.day(date, SPOT, LONDON, sun(date), buildings);
    }

    @Test
    void openGroundIsInSunWheneverTheSunIsUp() {
        ShadowDay day = study(MIDWINTER, List.of());

        assertThat(day.shadeMinutes()).isZero();
        assertThat(day.sunMinutes()).isGreaterThan(7 * 60); // London's shortest days are just under 8 hours
        assertThat(day.inShade()).isEmpty();
        assertThat(day.sunOnTheSpot()).hasSize(1);
        assertThat(day.blockers()).isEmpty();
        assertThat(day.summary()).isEqualTo("Nothing on the map shades this spot: it is in sun whenever the sun is up.");
    }

    @Test
    void aNarrowStreetNeverSeesTheWinterSun() {
        ShadowDay day = study(MIDWINTER, STREET);

        // At midwinter the London sun peaks near 15 degrees: a 30 m terrace 20 m away hides it all day.
        assertThat(day.sunMinutes()).isZero();
        assertThat(day.inShade()).hasSize(1);
        assertThat(day.summary()).isEqualTo("The buildings around it keep this spot in shade all day, mostly Hanover House.");
    }

    @Test
    void theSameStreetGetsTheMiddleOfTheDayInSummer() {
        ShadowDay day = study(MIDSUMMER, STREET);

        assertThat(day.sunMinutes()).isGreaterThan(4 * 60);
        assertThat(day.shadeMinutes()).isGreaterThan(60);
        assertThat(day.summary()).matches("(\\d+h|\\d+h \\d+m|\\d+ min) of sun on the spot and "
                + "(\\d+h|\\d+h \\d+m|\\d+ min) in the shade of a building, mostly .+\\.");
        // The midsummer sun rises in the north-east behind the low block, is taken by the terrace as it
        // comes round, returns over the middle of the day and is taken again in the late afternoon: the
        // windows have to alternate and cover the whole of the day the sun is up.
        assertThat(day.sunOnTheSpot()).hasSize(3);
        assertThat(day.inShade()).hasSize(2);
        assertThat(day.sunOnTheSpot().getFirst().end()).isEqualTo(day.inShade().getFirst().start());
        assertThat(day.inShade().getFirst().end()).isEqualTo(day.sunOnTheSpot().get(1).start());
        assertThat(day.sunMinutes() + day.shadeMinutes())
                .isEqualTo(study(MIDSUMMER, List.of()).sunMinutes());
    }

    @Test
    void eachBuildingIsCountedOnceWithItsNearestApproachAndWorstFirst() {
        ShadowDay day = study(MIDSUMMER, STREET);

        assertThat(day.blockers()).extracting(ShadowDay.BlockerSummary::name).doesNotHaveDuplicates();
        assertThat(day.blockers()).isSortedAccordingTo((a, b) -> Integer.compare(b.minutes(), a.minutes()));
        ShadowDay.BlockerSummary worst = day.blockers().getFirst();
        assertThat(worst.name()).isEqualTo("Hanover House");
        assertThat(worst.heightMeters()).isEqualTo(30);
        assertThat(worst.distanceMeters()).isBetween(1, 40);
        assertThat(worst.minutes()).isGreaterThan(30);
    }

    @Test
    void answersTheSceneSOwnMomentsInWords() {
        ShadowDay day = study(MIDWINTER, STREET);

        assertThat(day.atMoments()).hasSize(3); // call, middle and wrap
        assertThat(day.atMoments().getFirst().inShade()).isTrue();
        assertThat(day.atMoments().getFirst().blockedBy()).isEqualTo("Hanover House");
        assertThat(day.atMoments().getFirst().text()).matches("In the shadow of Hanover House at 09:00 \\(30.0 m, \\d+ m away\\)");
        assertThat(day.atMoments().get(1).inShade()).isTrue();
        // Wrap is at 16:00 on Christmas Eve, after the London sunset.
        assertThat(day.atMoments().getLast().sunUp()).isFalse();
        assertThat(day.atMoments().getLast().text()).isEqualTo("The sun is down at 16:00");
    }

    @Test
    void anUnnamedBuildingIsStillReported() {
        ShadowDay day = study(MIDSUMMER, List.of(square(null, 0, -12, 30, 40)));

        assertThat(day.blockers().getFirst().name()).isEqualTo("an unnamed building");
        assertThat(day.summary()).endsWith("mostly an unnamed building.");
    }

    @Test
    void withoutTheScenesTimesThereAreNoMoments() {
        SolarDay noTimes = SolarCalculator.day(MIDWINTER, SPOT, LONDON, null);

        assertThat(ShadowStudy.day(MIDWINTER, SPOT, LONDON, noTimes, STREET).atMoments()).isEmpty();
        assertThat(ShadowStudy.day(MIDWINTER, SPOT, LONDON, null, STREET).atMoments()).isEmpty();
    }
}
