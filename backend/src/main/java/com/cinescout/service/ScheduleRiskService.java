package com.cinescout.service;

import com.cinescout.domain.Location;
import com.cinescout.domain.LocationStatus;
import com.cinescout.domain.ProjectRole;
import com.cinescout.domain.Scene;
import com.cinescout.domain.SceneCover;
import com.cinescout.dto.ScheduleRiskResponse;
import com.cinescout.dto.ScheduleRiskResponse.RiskDay;
import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.schedulerisk.ScheduleRisk;
import com.cinescout.logistics.schedulerisk.Setting;
import com.cinescout.logistics.schedulerisk.Washout;
import com.cinescout.logistics.weather.WeatherClient;
import com.cinescout.logistics.weather.WeatherSeries;
import com.cinescout.persistence.BlockingTransactions;
import com.cinescout.repository.LocationRepository;
import com.cinescout.repository.SceneCoverRepository;
import com.cinescout.repository.SceneRepository;
import com.cinescout.logistics.LogisticsException;
import com.cinescout.logistics.LogisticsException.Kind;
import com.cinescout.resilience.Guard;
import com.cinescout.resilience.GuardFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Works out whether a shoot schedule survives its own weather.
 *
 * <p>The arithmetic is in {@link ScheduleRisk}, which has no database and no network in it. This
 * part gathers: which days shoot outside, where, whether they have a cover set, and what the
 * weather at those places actually did on the same dates in earlier years.
 *
 * <p>The record is read a calendar window at a time rather than a single date. One 4 October is
 * one observation; the week around it across several years is enough to say something. A day is
 * still a day of record either way, and the count of distinct years is carried through so a
 * figure resting on three of them can be marked as such instead of quoted.
 */
@Service
public class ScheduleRiskService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleRiskService.class);

    /** Days either side of the shoot date taken as comparable weather. */
    static final int WINDOW_DAYS = 3;

    /** How far back the record is read. Enough to be worth quoting, recent enough to still apply. */
    static final int YEARS_BACK = 15;

    private final SceneRepository scenes;
    private final LocationRepository locations;
    private final SceneCoverRepository covers;
    private final ProjectAccess access;
    private final BlockingTransactions db;
    private final WeatherClient weather;
    private final Guard guard;
    private final int maxVenues;

    public ScheduleRiskService(SceneRepository scenes, LocationRepository locations, SceneCoverRepository covers,
                               ProjectAccess access, BlockingTransactions db, WeatherClient weather,
                               GuardFactory guards,
                               @Value("${cinescout.schedule-risk.max-venues:12}") int maxVenues) {
        this.scenes = scenes;
        this.locations = locations;
        this.covers = covers;
        this.access = access;
        this.db = db;
        this.weather = weather;
        // Only an outage trips the breaker. A date the archive will not serve is our problem.
        this.guard = guards.create("schedule-risk-weather",
                error -> error instanceof LogisticsException e && e.isRetryable(),
                error -> error instanceof LogisticsException e && e.kind() != Kind.INVALID_REQUEST,
                open -> new LogisticsException(Kind.UNAVAILABLE,
                        "The schedule-risk weather breaker is open; the call was not made", open));
        this.maxVenues = maxVenues;
    }

    /** One shoot day, before its weather has been looked up. */
    private record Planned(LocalDate date, String venue, GeoPoint point, String setting,
                           boolean exterior, boolean assumed, boolean covered) {
    }

    public Mono<ScheduleRiskResponse> assess(UUID userId, UUID projectId, int contingencyDays) {
        return db.call(() -> plan(userId, projectId))
                .flatMap(planned -> withWeather(planned, contingencyDays));
    }

    private List<Planned> plan(UUID userId, UUID projectId) {
        access.project(userId, projectId, ProjectRole.VIEWER);
        Map<UUID, List<Location>> confirmed = locations
                .findVisibleByProjectAndStatus(projectId, userId, LocationStatus.CONFIRMED, Pageable.unpaged())
                .stream().collect(java.util.stream.Collectors.groupingBy(l -> l.getScene().getId()));
        Set<UUID> withCover = covers.findByProject(projectId).stream()
                .map(cover -> cover.getScene().getId())
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));

        // One entry per shoot day, not per scene: the weather stops a day, not a slate.
        Map<LocalDate, Planned> byDay = new LinkedHashMap<>();
        for (Scene scene : scenes.findVisibleByProject(projectId, userId, Pageable.unpaged()).getContent()) {
            LocalDate day = scene.getShootDateStart() != null ? scene.getShootDateStart() : scene.getShootDateEnd();
            if (day == null) {
                continue;
            }
            com.cinescout.domain.SceneRequirements requirements = scene.requirements();
            String analysed = requirements == null ? null : requirements.settingType();
            // The analysed field first, then the title, which for a screenplay is the slug line.
            String setting = analysed != null && !analysed.isBlank() ? analysed : scene.getTitle();
            boolean exterior = Setting.weatherCanStopAny(analysed, scene.getTitle());
            boolean guessed = exterior && Setting.assumedAny(analysed, scene.getTitle());
            List<Location> venues = confirmed.getOrDefault(scene.getId(), List.of());
            Location venue = venues.isEmpty() ? null : venues.getFirst();
            boolean covered = withCover.contains(scene.getId());

            Planned existing = byDay.get(day);
            // A day shooting several scenes takes the worst of them: it is only safe from the
            // weather if everything on it is, and it only has a cover if everything exposed does.
            if (existing == null) {
                byDay.put(day, new Planned(day, name(venue), point(venue), setting, exterior, guessed, covered));
            } else {
                byDay.put(day, new Planned(day,
                        existing.point() != null ? existing.venue() : name(venue),
                        existing.point() != null ? existing.point() : point(venue),
                        existing.exterior() ? existing.setting() : setting,
                        existing.exterior() || exterior,
                        existing.assumed() || guessed,
                        existing.covered() && covered));
            }
        }
        return List.copyOf(byDay.values());
    }

    private Mono<ScheduleRiskResponse> withWeather(List<Planned> planned, int contingencyDays) {
        List<Planned> needing = planned.stream()
                .filter(day -> day.exterior() && day.point() != null)
                .toList();
        if (needing.isEmpty()) {
            return Mono.just(respond(planned, Map.of(), contingencyDays, weather.attribution()));
        }
        // Pace the lookups: the archive is a shared service, and a long schedule would otherwise
        // be a few hundred calls at once.
        return Flux.fromIterable(needing)
                .take(maxVenues)
                .concatMap(day -> history(day).map(frequency -> Map.entry(day.date(), frequency))
                        .onErrorResume(error -> {
                            log.info("No weather record for {}: {}", day.date(), error.toString());
                            return Mono.empty();
                        }))
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .map(frequencies -> respond(planned, frequencies, contingencyDays, weather.attribution()));
    }

    /** The washout rate for one shoot day, from the same window in earlier years. */
    private Mono<ScheduleRisk.Frequency> history(Planned day) {
        List<Mono<WeatherSeries>> years = new ArrayList<>();
        for (int back = 1; back <= YEARS_BACK; back++) {
            LocalDate centre = day.date().minusYears(back);
            years.add(guard.call(() -> weather.history(day.point(),
                    centre.minusDays(WINDOW_DAYS), centre.plusDays(WINDOW_DAYS)))
                    .onErrorResume(error -> Mono.empty()));
        }
        return Flux.concat(years)
                .collectList()
                .map(series -> {
                    int observed = 0;
                    int unworkable = 0;
                    int withData = 0;
                    for (WeatherSeries one : series) {
                        if (one == null || one.days().isEmpty()) {
                            continue;
                        }
                        withData++;
                        observed += one.days().size();
                        unworkable += Washout.count(one.days());
                    }
                    return ScheduleRisk.frequency(unworkable, observed, withData);
                });
    }

    private ScheduleRiskResponse respond(List<Planned> planned, Map<LocalDate, ScheduleRisk.Frequency> rates,
                                         int contingencyDays, String attribution) {
        List<ScheduleRisk.Day> days = new ArrayList<>();
        Map<LocalDate, Planned> lookup = new LinkedHashMap<>();
        for (Planned day : planned) {
            lookup.put(day.date(), day);
            ScheduleRisk.Frequency rate = rates.get(day.date());
            double washout = rate == null || Double.isNaN(rate.rate()) ? 0 : rate.rate();
            int years = rate == null ? 0 : rate.years();
            days.add(new ScheduleRisk.Day(day.date(), day.venue(), day.exterior(), washout, years,
                    day.covered(), day.setting()));
        }
        ScheduleRisk.Assessment assessment = ScheduleRisk.assess(days, contingencyDays);

        return new ScheduleRiskResponse(
                assessment.shootDays(), assessment.exteriorDays(), assessment.coveredDays(),
                (int) planned.stream().filter(Planned::assumed).count(),
                contingencyDays, assessment.expectedLost(), assessment.overrunChance(),
                assessment.needForEighty(), assessment.needForNinety(),
                java.util.Arrays.stream(assessment.distribution()).boxed().toList(),
                assessment.riskiest().stream().map(day -> riskDay(day, lookup, rates)).toList(),
                ScheduleRisk.worthCovering(assessment).stream().map(day -> riskDay(day, lookup, rates)).toList(),
                assessment.thinEvidence().stream().map(day -> riskDay(day, lookup, rates)).toList(),
                assessment.summary(), attribution);
    }

    private static RiskDay riskDay(ScheduleRisk.Day day, Map<LocalDate, Planned> lookup,
                                   Map<LocalDate, ScheduleRisk.Frequency> rates) {
        ScheduleRisk.Frequency rate = rates.get(day.date());
        Planned planned = lookup.get(day.date());
        return new RiskDay(day.date(), day.venue(), day.why(), day.covered(),
                rate == null || Double.isNaN(rate.rate()) ? null : rate.rate() * 100,
                rate == null || Double.isNaN(rate.low()) ? null : rate.low() * 100,
                rate == null || Double.isNaN(rate.high()) ? null : rate.high() * 100,
                day.yearsOfRecord(), planned != null && planned.assumed(), day.why());
    }

    private static String name(Location venue) {
        return venue == null ? null : venue.getName();
    }

    private static GeoPoint point(Location venue) {
        if (venue == null || venue.getLatitude() == null || venue.getLongitude() == null) {
            return null;
        }
        return new GeoPoint(venue.getLatitude().doubleValue(), venue.getLongitude().doubleValue());
    }
}
