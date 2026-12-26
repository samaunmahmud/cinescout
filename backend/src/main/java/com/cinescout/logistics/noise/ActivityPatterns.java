package com.cinescout.logistics.noise;

import com.cinescout.logistics.places.PlaceKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * When each kind of noise source is likely to be making noise, and where that expectation comes from.
 *
 * <p>The surroundings report already says what is near a venue and how loud it is at close range. It treats
 * every source as always on, which a school at seven in the morning and a nightclub at eleven in the morning
 * plainly are not. This table gives each kind the hours it is actually likely to be heard in, so the report
 * can answer the question a first AD asks: <em>is it quiet when we are shooting?</em>
 *
 * <p><b>These are assumptions, not observations.</b> Nothing here is measured at the venue, and the report
 * says so. Each pattern carries the reasoning behind it in {@link Pattern#basis()}, which is shown to the
 * user, and every time can be overridden per deployment. The recce still has to listen.
 *
 * <h2>Where the hours come from</h2>
 * <ul>
 *   <li><b>Building sites.</b> Councils in England publish broadly the same permitted hours for noisy work:
 *       Hounslow, Stratford-on-Avon and Environmental Protection UK all give 8am to 6pm Monday to Friday,
 *       8am to 1pm Saturday, and none on Sundays or bank holidays; Canterbury starts weekdays at 7.30am.
 *       Environmental Protection UK is explicit that "These hours are not set by national law. They come
 *       from council guidance, from conditions attached to planning permission, and from the powers councils
 *       have under the Control of Pollution Act 1974." They are a convention, and sites get dispensations,
 *       so this is a default to check rather than a rule.</li>
 *   <li><b>Schools.</b> Weekdays in term, loudest around arrival, the middle of the day and pick-up. The
 *       Department for Education expects a school week of at least 32.5 hours, which is a 6.5-hour day, but
 *       individual start and finish times are set by each school. Term dates are set by each local authority
 *       or academy trust and there is no national list, so this pattern cannot know whether a given date is
 *       in term: it assumes term time on weekdays and says so.</li>
 *   <li><b>Everything else</b> is the obvious shape of the thing: a nightclub in the evening and the small
 *       hours, a church on Sunday morning, a road or a railway all day with a thinner night service.</li>
 * </ul>
 */
public final class ActivityPatterns {

    /**
     * One expectation about a source's hours.
     *
     * @param windows  when it is likely to be heard, in local time, in order and not overlapping
     * @param basis    why, in one sentence, shown with the report
     * @param assumed  true when the hours are a convention or a guess rather than something the data says;
     *                 every pattern here is, and the field exists so a future provider-backed pattern
     *                 (a published timetable, a council's consent) can say that it is not
     */
    public record Pattern(List<LocalWindow> windows, String basis, boolean assumed) {

        public Pattern(List<LocalWindow> windows, String basis) {
            this(windows, basis, true);
        }

        /** Nothing expected that day. */
        public static Pattern quiet(String basis) {
            return new Pattern(List.of(), basis, true);
        }

        public boolean silent() {
            return windows.isEmpty();
        }
    }

    private static final String SITE_HOURS_BASIS =
            "Assumed from the permitted hours for noisy building work that councils in England publish "
                    + "(8am-6pm weekdays, 8am-1pm Saturday, none Sunday or bank holidays). These are council "
                    + "guidance, not national law, and sites can be given a dispensation: check with the site.";

    private static final String SCHOOL_BASIS =
            "Assumed term-time weekday, loudest at arrival, the middle of the day and pick-up. Term dates and "
                    + "bell times are set by each school or council, so check whether this one is in term.";

    private ActivityPatterns() {
    }

    /** The default pattern for {@code kind} on a {@code shape} day, never null. */
    public static Pattern forKind(PlaceKind kind, DayShape shape) {
        Map<DayShape, Pattern> week = WEEK.get(kind);
        if (week == null) {
            return ALL_DAY;
        }
        return week.getOrDefault(shape, ALL_DAY);
    }

    /** A source with no known rhythm: assume it can be heard at any hour. */
    static final Pattern ALL_DAY = new Pattern(List.of(LocalWindow.of(0, 0, 24, 0)),
            "No daily rhythm assumed: it could be heard at any hour.", true);

    private static final Map<PlaceKind, Map<DayShape, Pattern>> WEEK = week();

    private static Map<PlaceKind, Map<DayShape, Pattern>> week() {
        Map<PlaceKind, Map<DayShape, Pattern>> week = new EnumMap<>(PlaceKind.class);

        week.put(PlaceKind.CONSTRUCTION, days(
                new Pattern(List.of(LocalWindow.of(8, 0, 18, 0)), SITE_HOURS_BASIS),
                new Pattern(List.of(LocalWindow.of(8, 0, 13, 0)), SITE_HOURS_BASIS),
                Pattern.quiet("No noisy building work is permitted on a Sunday under the hours councils publish."),
                Pattern.quiet("No noisy building work is permitted on a bank holiday under the hours councils publish.")));

        week.put(PlaceKind.SCHOOL, days(
                new Pattern(List.of(
                        LocalWindow.of(8, 15, 9, 15),   // arrival and the playground before the bell
                        LocalWindow.of(10, 30, 11, 0),  // morning break
                        LocalWindow.of(12, 0, 13, 30),  // lunch outside
                        LocalWindow.of(15, 0, 16, 0)),  // pick-up
                        SCHOOL_BASIS),
                Pattern.quiet("Schools are usually closed on a Saturday, though some let their grounds."),
                Pattern.quiet("Schools are usually closed on a Sunday, though some let their grounds."),
                Pattern.quiet("Schools are closed on a bank holiday.")));

        week.put(PlaceKind.NIGHTLIFE, days(
                new Pattern(List.of(LocalWindow.of(0, 0, 1, 0), LocalWindow.of(18, 0, 24, 0)),
                        "Assumed evening trade and turning out afterwards; a late licence pushes it later."),
                new Pattern(List.of(LocalWindow.of(0, 0, 2, 0), LocalWindow.of(12, 0, 24, 0)),
                        "Assumed all-day Saturday trade and turning out in the small hours."),
                new Pattern(List.of(LocalWindow.of(0, 0, 1, 0), LocalWindow.of(12, 0, 23, 0)),
                        "Assumed Sunday trade, usually ending earlier than the rest of the week."),
                new Pattern(List.of(LocalWindow.of(0, 0, 2, 0), LocalWindow.of(12, 0, 24, 0)),
                        "Assumed bank holiday trade, closer to a Saturday than a weekday.")));

        week.put(PlaceKind.PLACE_OF_WORSHIP, days(
                new Pattern(List.of(LocalWindow.of(8, 0, 9, 0), LocalWindow.of(18, 0, 19, 0)),
                        "Assumed bells on the hour and a weekday service; many are silent all week."),
                new Pattern(List.of(LocalWindow.of(10, 0, 16, 0)),
                        "Assumed Saturday weddings, and bell ringing practice in some towers."),
                new Pattern(List.of(LocalWindow.of(8, 0, 12, 30), LocalWindow.of(17, 30, 19, 0)),
                        "Assumed Sunday services, with bells before them."),
                new Pattern(List.of(LocalWindow.of(9, 0, 12, 0)),
                        "Assumed a bank holiday service, nearer a Sunday than a weekday.")));

        Pattern tradingDay = new Pattern(List.of(LocalWindow.of(9, 0, 23, 0)),
                "Assumed around a fixture or an event; nothing is expected when the ground is empty, so check "
                        + "the fixture list for the shoot day.");
        week.put(PlaceKind.STADIUM, days(tradingDay, tradingDay, tradingDay, tradingDay));

        // A road, a railway, an airport or a station runs all day with a thinner night service, so there is
        // no quiet window to find; they keep ALL_DAY by having no entry here. The same goes for a fire or
        // police station, whose whole point is that it turns out at any hour.
        return Collections.unmodifiableMap(week);
    }

    private static Map<DayShape, Pattern> days(Pattern weekday, Pattern saturday, Pattern sunday, Pattern bankHoliday) {
        Map<DayShape, Pattern> week = new EnumMap<>(DayShape.class);
        week.put(DayShape.WEEKDAY, weekday);
        week.put(DayShape.SATURDAY, saturday);
        week.put(DayShape.SUNDAY, sunday);
        week.put(DayShape.BANK_HOLIDAY, bankHoliday);
        return Collections.unmodifiableMap(week);
    }
}
