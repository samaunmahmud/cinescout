package com.cinescout.logistics.schedulerisk;

import com.cinescout.logistics.WeatherAdvisor;
import com.cinescout.logistics.weather.DailyWeather;

/**
 * Whether one recorded day would have stopped an exterior.
 *
 * <p>The thresholds are the ones {@link WeatherAdvisor} already warns at, deliberately: a risk
 * model that counted a day as lost while the day's own forecast card called it fine would be
 * two tools disagreeing in front of the same producer.
 *
 * <p>"Would have stopped it" is a blunter question than "was it pleasant". A shoot goes ahead in
 * drizzle and in a stiff breeze; it stops for real rain and for gusts that put a lamp over. The
 * line is drawn at the second, because setting it any lower makes the model recommend
 * contingency for weather nobody would actually have lost a day to.
 *
 * <p>Pure: no Spring, no network.
 */
public final class Washout {

    private Washout() {
    }

    /**
     * True when this day's recorded weather would have stopped an exterior.
     *
     * <p>A day with nothing recorded is not a washout. Treating missing data as bad weather would
     * quietly inflate every rate wherever the archive is patchy, which is exactly where the
     * figures are least able to stand up to it.
     */
    public static boolean stoppedTheShoot(DailyWeather day) {
        if (day == null) {
            return false;
        }
        return tooWet(day) || tooWindy(day);
    }

    static boolean tooWet(DailyWeather day) {
        return day.precipitationMm() != null && day.precipitationMm() >= WeatherAdvisor.RAIN_MM;
    }

    static boolean tooWindy(DailyWeather day) {
        Double gusts = day.windGustsMaxKmh() != null ? day.windGustsMaxKmh() : day.windSpeedMaxKmh();
        return gusts != null && gusts >= WeatherAdvisor.STRONG_GUSTS_KMH;
    }

    /** How many days in a recorded run would have stopped an exterior. */
    public static int count(java.util.List<DailyWeather> days) {
        return (int) days.stream().filter(Washout::stoppedTheShoot).count();
    }
}
