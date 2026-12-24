package com.cinescout.logistics.noise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.Month;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BankHolidaysTest {

    /**
     * Easter Sundays taken from the Gregorian computus, spot-checked against years whose dates are widely
     * published: the earliest and latest Easter of the century among them.
     */
    @ParameterizedTest
    @CsvSource({
            "2021, 2021-04-04",
            "2022, 2022-04-17",
            "2023, 2023-04-09",
            "2024, 2024-03-31",
            "2025, 2025-04-20",
            "2026, 2026-04-05",
            "2027, 2027-03-28",
            "2038, 2038-04-25", // the latest Easter can fall
            "2008, 2008-03-23"  // close to the earliest
    })
    void worksOutEasterSunday(int year, LocalDate expected) {
        assertThat(BankHolidays.easterSunday(year)).isEqualTo(expected);
    }

    @Test
    void movesNewYearsDayToTheMondayWhenItFallsAtAWeekend() {
        // 1 January 2022 was a Saturday.
        assertThat(BankHolidays.englandAndWales(2022)).contains(LocalDate.of(2022, Month.JANUARY, 3));
        assertThat(BankHolidays.englandAndWales(2022)).doesNotContain(LocalDate.of(2022, Month.JANUARY, 1));
    }

    @Test
    void givesChristmasAndBoxingDayDifferentSubstitutesWhenBothFallAtAWeekend() {
        // 25 December 2021 was a Saturday and 26 December a Sunday, so the substitutes were the Monday and Tuesday.
        Set<LocalDate> days = BankHolidays.englandAndWales(2021);
        assertThat(days).contains(LocalDate.of(2021, Month.DECEMBER, 27), LocalDate.of(2021, Month.DECEMBER, 28));
        assertThat(days).doesNotContain(LocalDate.of(2021, Month.DECEMBER, 25), LocalDate.of(2021, Month.DECEMBER, 26));
    }

    @Test
    void movesOnlyBoxingDayWhenChristmasIsOnASaturday() {
        // 25 December 2027 is a Saturday and 26 December a Sunday: the same shape as 2021.
        assertThat(BankHolidays.englandAndWales(2027))
                .contains(LocalDate.of(2027, Month.DECEMBER, 27), LocalDate.of(2027, Month.DECEMBER, 28));
    }

    @Test
    void keepsChristmasAndBoxingDayWhenTheyFallOnWeekdays() {
        // 25 December 2025 was a Thursday.
        assertThat(BankHolidays.englandAndWales(2025))
                .contains(LocalDate.of(2025, Month.DECEMBER, 25), LocalDate.of(2025, Month.DECEMBER, 26));
    }

    @Test
    void putsTheMayAndAugustHolidaysOnTheirMondays() {
        Set<LocalDate> days = BankHolidays.englandAndWales(2026);
        assertThat(days).contains(
                LocalDate.of(2026, Month.MAY, 4),    // first Monday in May
                LocalDate.of(2026, Month.MAY, 25),   // last Monday in May
                LocalDate.of(2026, Month.AUGUST, 31) // last Monday in August
        );
    }

    @Test
    void givesEightHolidaysEveryYear() {
        for (int year = 2020; year <= 2040; year++) {
            assertThat(BankHolidays.englandAndWales(year))
                    .as("bank holidays in %d", year)
                    .hasSize(8);
        }
    }

    @Test
    void neverPutsAHolidayAtAWeekendExceptTheEasterOnes() {
        for (int year = 2020; year <= 2040; year++) {
            LocalDate goodFriday = BankHolidays.easterSunday(year).minusDays(2);
            for (LocalDate day : BankHolidays.englandAndWales(year)) {
                if (day.equals(goodFriday)) {
                    continue; // Good Friday is always a Friday; Easter Monday always a Monday
                }
                assertThat(day.getDayOfWeek().getValue())
                        .as("%s should not be at a weekend", day)
                        .isLessThanOrEqualTo(5);
            }
        }
    }

    @Test
    void recognisesADateAsABankHoliday() {
        assertThat(BankHolidays.isBankHoliday(LocalDate.of(2026, Month.DECEMBER, 25))).isTrue();
        assertThat(BankHolidays.isBankHoliday(LocalDate.of(2026, Month.DECEMBER, 24))).isFalse();
    }
}
