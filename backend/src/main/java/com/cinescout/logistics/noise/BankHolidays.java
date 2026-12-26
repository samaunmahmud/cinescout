package com.cinescout.logistics.noise;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The England and Wales bank holidays of a year, worked out from their rules rather than fetched.
 *
 * <p>Building sites and schools keep different hours on a bank holiday, so the quiet-hours timeline needs to
 * know which days those are. The permanent holidays follow fixed rules:
 *
 * <ul>
 *   <li>New Year's Day, Christmas Day and Boxing Day are on fixed dates, moved to the next weekday when they
 *       fall at a weekend (the "substitute day").</li>
 *   <li>Good Friday and Easter Monday hang off Easter Sunday, which the Gregorian computus gives.</li>
 *   <li>The early May bank holiday is the first Monday in May, the spring one the last Monday in May and the
 *       summer one the last Monday in August.</li>
 * </ul>
 *
 * <p><b>What this does not know.</b> Parliament and the Crown add one-off holidays (a coronation, a jubilee)
 * and occasionally move one, and those cannot be derived from a rule. Scotland and Northern Ireland keep a
 * different list. A report that leans on this says so, and
 * {@link QuietHoursPlanner} takes any {@code Predicate<LocalDate>} instead, so a
 * deployment that wants the authoritative list can feed in GOV.UK's published one
 * (<a href="https://www.gov.uk/bank-holidays.json">gov.uk/bank-holidays.json</a>, Open Government Licence v3.0)
 * without changing anything else.
 */
public final class BankHolidays {

    private BankHolidays() {
    }

    /** The England and Wales bank holidays falling in {@code year}, in date order. */
    public static Set<LocalDate> englandAndWales(int year) {
        Set<LocalDate> days = new LinkedHashSet<>();
        days.add(substitute(LocalDate.of(year, Month.JANUARY, 1), days));

        LocalDate easterSunday = easterSunday(year);
        days.add(easterSunday.minusDays(2)); // Good Friday
        days.add(easterSunday.plusDays(1));  // Easter Monday

        days.add(LocalDate.of(year, Month.MAY, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.MONDAY)));
        days.add(LocalDate.of(year, Month.MAY, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY)));
        days.add(LocalDate.of(year, Month.AUGUST, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY)));

        // Christmas is taken first: when both fall at a weekend Boxing Day's substitute lands after it.
        LocalDate christmas = substitute(LocalDate.of(year, Month.DECEMBER, 25), days);
        days.add(christmas);
        days.add(substitute(LocalDate.of(year, Month.DECEMBER, 26), days));
        return Collections.unmodifiableSet(days);
    }

    /** True when {@code date} is an England and Wales bank holiday by these rules. */
    public static boolean isBankHoliday(LocalDate date) {
        return englandAndWales(date.getYear()).contains(date);
    }

    /**
     * {@code date} itself on a weekday, else the next weekday that is not already a holiday. Boxing Day on a
     * Sunday moves to the Tuesday because the Monday is already Christmas Day's substitute.
     */
    private static LocalDate substitute(LocalDate date, Set<LocalDate> taken) {
        LocalDate day = date;
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY || taken.contains(day)) {
            day = day.plusDays(1);
        }
        return day;
    }

    /**
     * Easter Sunday in the Gregorian calendar, by the anonymous Gregorian computus (Meeus/Jones/Butcher).
     * Valid for any year of the Gregorian calendar.
     */
    static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }
}
