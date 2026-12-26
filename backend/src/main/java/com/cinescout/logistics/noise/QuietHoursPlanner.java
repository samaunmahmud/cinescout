package com.cinescout.logistics.noise;

import com.cinescout.logistics.places.PlaceKind;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Works out, for each shoot day, when the sources around a venue are expected to be heard and which
 * stretches are left clear for dialogue.
 *
 * <p>The method is plain interval arithmetic. Each source contributes the windows its
 * {@link ActivityPatterns pattern} gives for that kind of day, clipped to the hours the unit is actually on
 * set. Those windows are merged into one busy set, and the gaps in the shoot window that the busy set leaves
 * are the quiet windows. A gap shorter than {@code minQuietMinutes} is dropped: a four-minute lull between
 * two trains is not somewhere you can record a scene.
 *
 * <p>Only the sources the surroundings report already found are considered, and only the hours are predicted:
 * nothing here measures a sound level, and the result is explicitly a prompt for the recce.
 */
public final class QuietHoursPlanner {

    /** The working day assumed when a scene has no call and wrap time. */
    static final LocalWindow DEFAULT_SHOOT_DAY = LocalWindow.of(8, 0, 18, 0);

    /** A source near enough to matter but with a name the map does not give. */
    public record Source(PlaceKind kind, String name, int distanceMeters) {
    }

    private QuietHoursPlanner() {
    }

    /**
     * @param dates           the shoot days, in order
     * @param sources         the noise sources the map found near the venue
     * @param call            the scene's call time, or null
     * @param wrap            the scene's wrap time, or null
     * @param bankHoliday     whether a date is a bank holiday where the venue is
     * @param minQuietMinutes the shortest gap worth calling a quiet window
     */
    public static List<NoiseDay> days(List<LocalDate> dates, List<Source> sources, LocalTime call, LocalTime wrap,
                                      Predicate<LocalDate> bankHoliday, int minQuietMinutes) {
        List<NoiseDay> days = new ArrayList<>();
        for (LocalDate date : dates) {
            days.add(day(date, sources, call, wrap, bankHoliday.test(date), minQuietMinutes));
        }
        return List.copyOf(days);
    }

    /** As {@link #days} but with the bank holidays of England and Wales worked out from their rules. */
    public static List<NoiseDay> days(List<LocalDate> dates, List<Source> sources, LocalTime call, LocalTime wrap,
                                      int minQuietMinutes) {
        return days(dates, sources, call, wrap, BankHolidays::isBankHoliday, minQuietMinutes);
    }

    static NoiseDay day(LocalDate date, List<Source> sources, LocalTime call, LocalTime wrap, boolean bankHoliday,
                        int minQuietMinutes) {
        DayShape shape = shapeOf(date, bankHoliday);
        boolean assumedWindow = call == null || wrap == null || !wrap.isAfter(call);
        LocalWindow shootWindow = assumedWindow ? DEFAULT_SHOOT_DAY : new LocalWindow(call, wrap);

        List<NoiseDay.SourceDay> perSource = new ArrayList<>();
        List<LocalWindow> busy = new ArrayList<>();
        for (Source source : sources) {
            ActivityPatterns.Pattern pattern = ActivityPatterns.forKind(source.kind(), shape);
            List<LocalWindow> inWindow = clip(pattern.windows(), shootWindow);
            busy.addAll(inWindow);
            perSource.add(new NoiseDay.SourceDay(source.kind().name(), source.name(), source.distanceMeters(),
                    inWindow, pattern == ActivityPatterns.ALL_DAY, pattern.assumed(), pattern.basis()));
        }

        List<LocalWindow> merged = merge(busy);
        List<LocalWindow> quiet = gaps(merged, shootWindow).stream()
                .filter(gap -> gap.minutes() >= minQuietMinutes)
                .sorted(Comparator.comparingLong(LocalWindow::minutes).reversed()
                        .thenComparing(Comparator.naturalOrder()))
                .toList();
        long covered = merged.stream().mapToLong(LocalWindow::minutes).sum();
        return new NoiseDay(date, shape, shootWindow, assumedWindow, List.copyOf(perSource), quiet, covered);
    }

    static DayShape shapeOf(LocalDate date, boolean bankHoliday) {
        if (bankHoliday) {
            return DayShape.BANK_HOLIDAY;
        }
        return switch (date.getDayOfWeek()) {
            case SATURDAY -> DayShape.SATURDAY;
            case SUNDAY -> DayShape.SUNDAY;
            default -> DayShape.WEEKDAY;
        };
    }

    /** Each window's overlap with {@code bounds}, dropping those that fall outside it. */
    static List<LocalWindow> clip(List<LocalWindow> windows, LocalWindow bounds) {
        List<LocalWindow> clipped = new ArrayList<>();
        for (LocalWindow window : windows) {
            LocalWindow part = window.clampTo(bounds);
            if (part != null) {
                clipped.add(part);
            }
        }
        return List.copyOf(clipped);
    }

    /** The windows as few non-overlapping windows as possible, in order. Windows that merely touch are joined. */
    static List<LocalWindow> merge(List<LocalWindow> windows) {
        if (windows.isEmpty()) {
            return List.of();
        }
        List<LocalWindow> sorted = new ArrayList<>(windows);
        sorted.sort(Comparator.naturalOrder());
        List<LocalWindow> merged = new ArrayList<>();
        LocalTime start = sorted.get(0).start();
        LocalTime end = sorted.get(0).end();
        for (LocalWindow window : sorted.subList(1, sorted.size())) {
            if (window.start().isAfter(end)) {
                merged.add(new LocalWindow(start, end));
                start = window.start();
                end = window.end();
            } else if (window.end().isAfter(end)) {
                end = window.end();
            }
        }
        merged.add(new LocalWindow(start, end));
        return List.copyOf(merged);
    }

    /** The parts of {@code bounds} that {@code merged} (non-overlapping, in order) does not cover. */
    static List<LocalWindow> gaps(List<LocalWindow> merged, LocalWindow bounds) {
        List<LocalWindow> gaps = new ArrayList<>();
        LocalTime cursor = bounds.start();
        for (LocalWindow window : merged) {
            if (window.start().isAfter(cursor)) {
                gaps.add(new LocalWindow(cursor, window.start()));
            }
            if (window.end().isAfter(cursor)) {
                cursor = window.end();
            }
        }
        if (bounds.end().isAfter(cursor)) {
            gaps.add(new LocalWindow(cursor, bounds.end()));
        }
        return List.copyOf(gaps);
    }

    /** The kinds that keep a calendar, for callers that want to explain the feature. */
    public static Set<PlaceKind> scheduledKinds() {
        return Set.of(PlaceKind.CONSTRUCTION, PlaceKind.SCHOOL, PlaceKind.NIGHTLIFE,
                PlaceKind.PLACE_OF_WORSHIP, PlaceKind.STADIUM);
    }
}
