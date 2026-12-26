package com.cinescout.logistics.shootorder;

import com.cinescout.logistics.shootorder.ShootPlan.Broken;
import com.cinescout.logistics.shootorder.ShootPlan.Day;
import com.cinescout.logistics.shootorder.ShootPlan.Fixed;
import com.cinescout.logistics.shootorder.ShootPlan.Move;
import com.cinescout.logistics.shootorder.ShootPlan.Options;
import com.cinescout.logistics.shootorder.ShootPlan.Person;
import com.cinescout.logistics.shootorder.ShootPlan.Plan;
import com.cinescout.logistics.shootorder.ShootPlan.Rule;
import com.cinescout.logistics.shootorder.ShootPlan.SceneWork;
import com.cinescout.logistics.shootorder.ShootPlan.Status;
import com.cinescout.logistics.shootorder.ShootPlan.Terms;
import com.cinescout.logistics.shootorder.ShootPlan.VenueDay;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** From a schedule to a question and back: what may move, what may not, and what is said about each. */
class ShootPlanTest {

    /** A Monday, so four days in a row have no weekend in them. */
    private static final LocalDate MON = LocalDate.of(2027, 3, 1);
    private static final LocalDate TUE = MON.plusDays(1);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate THU = MON.plusDays(3);
    private static final Options FREE = new Options(Set.of(), false, false);

    private static SceneWork scene(LocalDate start, LocalDate end, List<Integer> venues, String call, String wrap, String... cast) {
        return new SceneWork(UUID.randomUUID(), start, end, List.of(cast), venues, call == null ? null : LocalTime.parse(call),
                wrap == null ? null : LocalTime.parse(wrap));
    }

    private static SceneWork scene(LocalDate date, String... cast) {
        return scene(date, date, List.of(), null, null, cast);
    }

    private static Terms rate(long pence) {
        return new Terms(pence, null, null);
    }

    /** Mara works Monday and Thursday; Jones the two days between. As scheduled, Mara waits twice. */
    private static List<SceneWork> maraWaits() {
        return List.of(scene(MON, "MARA"), scene(TUE, "JONES"), scene(WED, "JONES"), scene(THU, "MARA"));
    }

    private static LocalDate takes(Plan plan, LocalDate date) {
        return plan.days().stream().filter(day -> day.date().equals(date)).map(Day::takesFrom).findFirst().orElseThrow();
    }

    @Test
    void countsDaysUntilEverybodyWhoCouldWaitHasARate() {
        Plan days = ShootPlan.plan(maraWaits(), Map.of("MARA", rate(50_000)), List.of(), FREE);
        Plan money = ShootPlan.plan(maraWaits(), Map.of("MARA", rate(50_000), "JONES", rate(20_000)), List.of(), FREE);

        assertThat(days.inMoney()).isFalse();
        assertThat(days.costNow()).isEqualTo(2);
        assertThat(money.inMoney()).isTrue();
        assertThat(money.costNow()).isEqualTo(100_000);
        assertThat(money.costThen()).isZero();
        assertThat(money.status()).isEqualTo(Status.BEST);
        assertThat(money.cast()).filteredOn(person -> person.name().equals("MARA"))
                .extracting(Person::works, Person::waitsNow, Person::waitsThen).containsExactly(org.assertj.core.groups.Tuple.tuple(2, 2L, 0L));
    }

    @Test
    void somebodyWithOneDayNeedsNoRate() {
        List<SceneWork> scenes = new ArrayList<>(maraWaits());
        scenes.add(scene(TUE, "WAITER"));

        Plan plan = ShootPlan.plan(scenes, Map.of("MARA", rate(1), "JONES", rate(1)), List.of(), FREE);

        assertThat(plan.inMoney()).isTrue();
        assertThat(plan.cast()).filteredOn(person -> !person.mayWait()).extracting(Person::name).containsExactly("WAITER");
    }

    @Test
    void everySceneOfADayMovesWithIt() {
        SceneWork lunch = scene(THU, "MARA");
        SceneWork silent = scene(THU);
        List<SceneWork> scenes = List.of(scene(MON, "MARA"), scene(TUE, "JONES"), scene(WED, "JONES"), lunch, silent);

        Plan plan = ShootPlan.plan(scenes, Map.of(), List.of(), new Options(Set.of(MON, TUE), false, false));

        // Monday and Tuesday stay, so Jones's second day can only change places with Mara's: nothing is gained.
        assertThat(plan.moves()).isEmpty();

        Plan free = ShootPlan.plan(scenes, Map.of(), List.of(), new Options(Set.of(MON), false, false));
        assertThat(free.moves()).filteredOn(move -> Set.of(lunch.id(), silent.id()).contains(move.scene()))
                .hasSize(2).extracting(Move::start).containsOnly(TUE);
    }

    @Test
    void aSceneOverSeveralDaysStaysWholeAndIsNotSplitByADayOff() {
        // Friday and Monday: a weekend between them that a two-day scene cannot straddle.
        LocalDate fri = MON.plusDays(4);
        LocalDate nextMon = MON.plusDays(7);
        SceneWork chase = scene(WED, THU, List.of(), null, null, "MARA");
        List<SceneWork> scenes = List.of(scene(TUE, "MARA"), chase, scene(fri, "JONES"), scene(nextMon, "MARA"));

        Plan plan = ShootPlan.plan(scenes, Map.of(), List.of(), FREE);

        assertThat(plan.costNow()).isEqualTo(1);
        assertThat(plan.costThen()).isZero();
        assertThat(plan.moves()).filteredOn(move -> move.scene().equals(chase.id()))
                .allSatisfy(move -> assertThat(move.end()).isEqualTo(move.start().plusDays(1)).isBeforeOrEqualTo(fri));
    }

    @Test
    void aBookedVenueStaysPutAndSoDoesADayTheUserKeeps() {
        List<SceneWork> scenes = List.of(scene(MON, "MARA"), scene(TUE, "JONES"), scene(WED, "JONES"),
                scene(THU, THU, List.of(7), null, null, "MARA"));

        Plan plan = ShootPlan.plan(scenes, Map.of(), List.of(new VenueDay(7, THU, true)), new Options(Set.of(MON), false, false));

        assertThat(plan.days()).extracting(Day::fixed).containsExactly(Fixed.KEPT, null, null, Fixed.VENUE_BOOKED);
        assertThat(plan.costThen()).isEqualTo(plan.costNow());
        assertThat(plan.moves()).isEmpty();
    }

    @Test
    void nobodyIsMovedToADayTheyOrTheirVenueCannotDo() {
        // The free answer puts Mara's two days together at one end or the other; each end is ruled out for a different reason.
        List<SceneWork> scenes = List.of(scene(MON, "MARA"), scene(TUE, "JONES"), scene(WED, "JONES"),
                scene(THU, THU, List.of(7), null, null, "MARA"));
        List<VenueDay> shut = List.of(new VenueDay(7, MON, false), new VenueDay(7, TUE, false));
        Map<String, Terms> terms = Map.of("MARA", new Terms(null, null, THU), "JONES", new Terms(null, TUE, null));

        Plan plan = ShootPlan.plan(scenes, terms, shut, FREE);

        // Jones cannot do Monday, so Mara opens; the venue is shut until Wednesday, so she cannot follow on.
        assertThat(plan.status()).isEqualTo(Status.BEST);
        assertThat(takes(plan, MON)).isEqualTo(MON);
        assertThat(plan.costThen()).isEqualTo(2);
    }

    @Test
    void aNightShootIsNotFollowedByAnEarlyCall() {
        SceneWork night = scene(THU, THU, List.of(), "19:00", "05:00", "MARA");
        List<SceneWork> scenes = List.of(scene(MON, MON, List.of(), "08:00", "18:00", "MARA"), scene(TUE, TUE, List.of(), "08:00", "18:00", "JONES"),
                scene(WED, WED, List.of(), "08:00", "18:00", "JONES"), night);

        Plan plan = ShootPlan.plan(scenes, Map.of(), List.of(), FREE);

        // Mara's days can only be joined with the night last, after everything called at eight.
        assertThat(plan.costThen()).isZero();
        assertThat(takes(plan, THU)).isEqualTo(THU);
        assertThat(takes(plan, WED)).isEqualTo(MON);
        assertThat(plan.withoutTimes()).isZero();
    }

    @Test
    void saysWhatIsBrokenTodayAndThatNoOrderCanMendIt() {
        List<SceneWork> scenes = List.of(scene(MON, "MARA"), scene(TUE, "MARA"));

        Plan plan = ShootPlan.plan(scenes, Map.of("MARA", new Terms(null, null, MON)), List.of(), FREE);

        assertThat(plan.status()).isEqualTo(Status.NO_ORDER);
        assertThat(plan.costThen()).isNull();
        assertThat(plan.moves()).isEmpty();
        assertThat(plan.brokenNow()).containsExactly(new Broken(Rule.CAST_AWAY, TUE, "MARA", null));
    }

    @Test
    void pricesTheRuleThatKeepsAVenueTogether() {
        // Two days at each of two places. Kept together, Mara or Jones waits; free to come back, neither would.
        List<SceneWork> scenes = List.of(
                scene(MON, MON, List.of(1), null, null, "MARA"), scene(TUE, TUE, List.of(1), null, null, "JONES", "KAPLAN"),
                scene(WED, WED, List.of(2), null, null, "MARA", "JONES"), scene(THU, THU, List.of(2), null, null, "KAPLAN"));

        Plan together = ShootPlan.plan(scenes, Map.of(), List.of(), new Options(Set.of(), true, false));
        Plan apart = ShootPlan.plan(scenes, Map.of(), List.of(), FREE);

        assertThat(together.costApart()).isEqualTo(apart.costThen()).isLessThan(together.costThen());
        assertThat(apart.costApart()).isNull();
    }

    @Test
    void daysOffCountOnlyWhenTheyArePaid() {
        LocalDate nextMon = MON.plusDays(7);
        List<SceneWork> scenes = List.of(scene(MON.plusDays(4), "MARA"), scene(nextMon, "MARA"));

        assertThat(ShootPlan.plan(scenes, Map.of(), List.of(), FREE).costNow()).isZero();
        Plan paid = ShootPlan.plan(scenes, Map.of(), List.of(), new Options(Set.of(), false, true));
        assertThat(paid.costNow()).isEqualTo(2);
        assertThat(paid.cast().getFirst().waitsNow()).isEqualTo(2);
    }

    @Test
    void turnsAwayWhatItCannotAnswer() {
        assertThat(ShootPlan.plan(List.of(), Map.of(), List.of(), FREE).status()).isEqualTo(Status.NOTHING_TO_ORDER);
        assertThat(ShootPlan.plan(List.of(scene(MON, "MARA")), Map.of(), List.of(), FREE).status()).isEqualTo(Status.NOTHING_TO_ORDER);
        // A mistyped year must not be walked day by day.
        assertThat(ShootPlan.plan(List.of(scene(MON, MON.plusYears(5000), List.of(), null, null)), Map.of(), List.of(), FREE).status())
                .isEqualTo(Status.TOO_BIG);
    }
}
