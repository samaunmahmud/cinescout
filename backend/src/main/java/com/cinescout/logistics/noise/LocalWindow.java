package com.cinescout.logistics.noise;

import java.time.LocalTime;

/**
 * A stretch of a day in local wall-clock time, {@code start} inclusive and {@code end} exclusive.
 *
 * <p>Kept within one day: a source that runs past midnight (a nightclub) is written as two windows, one
 * closing at midnight and one opening the next day, so every window belongs to exactly one date.
 */
public record LocalWindow(LocalTime start, LocalTime end) implements Comparable<LocalWindow> {

    /** Midnight as the end of a day, which {@link LocalTime} cannot hold: 23:59:59.999999999. */
    public static final LocalTime END_OF_DAY = LocalTime.MAX;

    public LocalWindow {
        if (start == null || end == null) {
            throw new IllegalArgumentException("A window needs both ends");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("A window must end after it starts: " + start + " to " + end);
        }
    }

    public static LocalWindow of(int startHour, int startMinute, int endHour, int endMinute) {
        return new LocalWindow(LocalTime.of(startHour, startMinute),
                endHour == 24 ? END_OF_DAY : LocalTime.of(endHour, endMinute));
    }

    public boolean overlaps(LocalWindow other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    /** The part of this window inside {@code other}, or null when they do not overlap. */
    public LocalWindow clampTo(LocalWindow other) {
        LocalTime from = start.isAfter(other.start) ? start : other.start;
        LocalTime to = end.isBefore(other.end) ? end : other.end;
        return to.isAfter(from) ? new LocalWindow(from, to) : null;
    }

    public long minutes() {
        return java.time.Duration.between(start, end).toMinutes();
    }

    @Override
    public int compareTo(LocalWindow other) {
        int byStart = start.compareTo(other.start);
        return byStart != 0 ? byStart : end.compareTo(other.end);
    }
}
