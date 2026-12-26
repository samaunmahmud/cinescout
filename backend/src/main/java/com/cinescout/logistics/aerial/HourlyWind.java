package com.cinescout.logistics.aerial;

import java.time.LocalDateTime;

/**
 * One hour of wind at a venue, at the heights the forecast reports it.
 *
 * <p>Speeds are km/h, Open-Meteo's default. Any level may be null: the default model is a blend, and a
 * coarser model filling a gap may not carry every height.
 *
 * @param time    the hour, in the venue's own time zone
 * @param gust10m the strongest gust in the preceding hour at 10 m; the forecast reports gusts at no other height
 */
public record HourlyWind(
        LocalDateTime time,
        Double speed10m,
        Double speed80m,
        Double speed120m,
        Double speed180m,
        Double gust10m
) {

    /** The level speeds in {@link WindProfile#LEVELS} order. */
    public Double[] levels() {
        return new Double[]{speed10m, speed80m, speed120m, speed180m};
    }
}
