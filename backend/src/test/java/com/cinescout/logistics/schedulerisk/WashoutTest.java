package com.cinescout.logistics.schedulerisk;

import com.cinescout.logistics.weather.DailyWeather;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Whether one recorded day would have stopped an exterior. */
class WashoutTest {

    private static DailyWeather day(Double rainMm, Double gustsKmh) {
        return new DailyWeather(LocalDate.parse("2026-10-04"), null, 14.0, 8.0,
                rainMm, null, null, gustsKmh, null);
    }

    @Test
    void realRainStopsItAndDrizzleDoesNot() {
        // A shoot goes ahead in drizzle. Setting the line lower would recommend contingency for
        // weather nobody would actually have lost a day to.
        assertThat(Washout.stoppedTheShoot(day(12.0, null))).isTrue();
        assertThat(Washout.stoppedTheShoot(day(0.8, null))).isFalse();
    }

    @Test
    void gustsThatWouldPutALampOverStopItAndAStiffBreezeDoesNot() {
        assertThat(Washout.stoppedTheShoot(day(null, 70.0))).isTrue();
        assertThat(Washout.stoppedTheShoot(day(null, 28.0))).isFalse();
    }

    @Test
    void theSustainedWindIsUsedWhenNoGustWasRecorded() {
        DailyWeather windyButNoGustFigure = new DailyWeather(LocalDate.parse("2026-10-04"), null,
                14.0, 8.0, 0.0, null, 64.0, null, null);

        assertThat(Washout.stoppedTheShoot(windyButNoGustFigure)).isTrue();
    }

    @Test
    void aDayWithNothingRecordedIsNotAWashout() {
        // Treating missing data as bad weather inflates every rate wherever the archive is
        // patchy, which is exactly where the figures are least able to stand up to it.
        assertThat(Washout.stoppedTheShoot(day(null, null))).isFalse();
        assertThat(Washout.stoppedTheShoot(null)).isFalse();
    }

    @Test
    void countingARunGivesTheNumeratorForTheWashoutRate() {
        assertThat(Washout.count(Arrays.asList(
                day(0.0, 5.0), day(9.0, 5.0), day(0.1, 80.0), day(null, null), day(2.0, 10.0))))
                .isEqualTo(2);
    }

    @Test
    void theLineIsTheSameOneTheForecastCardAlreadyWarnsAt() {
        // Two tools disagreeing in front of the same producer is worse than either alone.
        assertThat(Washout.stoppedTheShoot(day(com.cinescout.logistics.WeatherAdvisor.RAIN_MM, null))).isTrue();
        assertThat(Washout.stoppedTheShoot(day(null, com.cinescout.logistics.WeatherAdvisor.STRONG_GUSTS_KMH))).isTrue();
    }
}
