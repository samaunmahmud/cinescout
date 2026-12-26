package com.cinescout.service;

import com.cinescout.domain.Location;
import com.cinescout.domain.LocationStatus;
import com.cinescout.domain.ProjectRole;
import com.cinescout.domain.Scene;
import com.cinescout.dto.RestResponse;
import com.cinescout.logistics.GeoPoint;
import com.cinescout.logistics.fatigue.Turnaround;
import com.cinescout.logistics.routing.Route;
import com.cinescout.logistics.routing.RouteCache;
import com.cinescout.persistence.BlockingTransactions;
import com.cinescout.repository.LocationRepository;
import com.cinescout.repository.SceneRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads a project's schedule for how much rest it leaves, and hands it to {@link Turnaround}.
 *
 * <p>Gathering only: all the arithmetic is in {@code Turnaround}, which has no database in it.
 *
 * <p>The overnight move — from the last venue of one day to the first of the next — is a thing
 * nothing else in CineScout works out. The company-move report covers moves <em>within</em> a day,
 * between scenes. This one is the move people make overnight, and it comes out of whatever the
 * route cache already holds. Nothing is looked up: a safety report should not spend the project's
 * routing budget, and a move with no route on record is reported as unknown rather than estimated
 * from a straight line.
 */
@Service
public class RestService {

    private final SceneRepository scenes;
    private final LocationRepository locations;
    private final ProjectAccess access;
    private final BlockingTransactions db;
    private final RouteCache routes;

    public RestService(SceneRepository scenes, LocationRepository locations, ProjectAccess access,
                       BlockingTransactions db, RouteCache routes) {
        this.scenes = scenes;
        this.locations = locations;
        this.access = access;
        this.db = db;
        this.routes = routes;
    }

    /** One shoot day as gathered, before the move into it is known. */
    private record Planned(LocalDate date, LocalTime call, LocalTime wrap, String venue, GeoPoint point) {
    }

    public Mono<RestResponse> rest(UUID userId, UUID projectId) {
        return db.call(() -> read(userId, projectId));
    }

    private RestResponse read(UUID userId, UUID projectId) {
        access.project(userId, projectId, ProjectRole.VIEWER);
        Map<UUID, List<Location>> confirmed = locations
                .findVisibleByProjectAndStatus(projectId, userId, LocationStatus.CONFIRMED, Pageable.unpaged())
                .stream().collect(java.util.stream.Collectors.groupingBy(l -> l.getScene().getId()));

        // One entry per shoot day. Where a day holds several scenes the earliest call and the latest
        // wrap are the day: the unit is there for all of it, whatever any one scene says.
        Map<LocalDate, Planned> byDay = new LinkedHashMap<>();
        for (Scene scene : scenes.findVisibleByProject(projectId, userId, Pageable.unpaged()).getContent()) {
            LocalDate date = scene.getShootDateStart() != null ? scene.getShootDateStart() : scene.getShootDateEnd();
            if (date == null || scene.getCallTime() == null || scene.getWrapTime() == null) {
                continue;
            }
            List<Location> venues = confirmed.getOrDefault(scene.getId(), List.of());
            Location venue = venues.isEmpty() ? null : venues.getFirst();
            Planned existing = byDay.get(date);
            if (existing == null) {
                byDay.put(date, new Planned(date, scene.getCallTime(), scene.getWrapTime(), name(venue), point(venue)));
            } else {
                byDay.put(date, new Planned(date,
                        earlier(existing.call(), scene.getCallTime()),
                        later(existing.wrap(), existing.call(), scene.getWrapTime(), scene.getCallTime()),
                        existing.point() != null ? existing.venue() : name(venue),
                        existing.point() != null ? existing.point() : point(venue)));
            }
        }

        List<Planned> ordered = byDay.values().stream().sorted(Comparator.comparing(Planned::date)).toList();
        int known = 0;
        int unknown = 0;
        List<Turnaround.Day> days = new ArrayList<>(ordered.size());
        Map<LocalDate, String[]> movedFrom = new LinkedHashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            Planned day = ordered.get(i);
            Integer moveIn = null;
            if (i > 0) {
                Planned before = ordered.get(i - 1);
                if (before.point() != null && day.point() != null) {
                    if (before.point().equals(day.point())) {
                        // Same venue two days running: there is no move to make, which is a known
                        // zero rather than an unknown.
                        moveIn = 0;
                        known++;
                        movedFrom.put(day.date(), new String[]{before.venue(), day.venue()});
                    } else {
                        Optional<Optional<Route>> cached = routes.find(before.point(), day.point());
                        if (cached.isPresent() && cached.get().isPresent()) {
                            moveIn = (int) Math.ceil(cached.get().get().durationSeconds() / 60.0);
                            known++;
                            movedFrom.put(day.date(), new String[]{before.venue(), day.venue()});
                        } else {
                            unknown++;
                        }
                    }
                } else {
                    unknown++;
                }
            }
            days.add(new Turnaround.Day(day.date(), day.call(), day.wrap(), day.venue(), moveIn));
        }

        return respond(Turnaround.read(days), movedFrom, known, unknown);
    }

    private static RestResponse respond(Turnaround.Report report, Map<LocalDate, String[]> movedFrom,
                                        int known, int unknown) {
        List<RestResponse.Worked> worked = report.days().stream()
                .map(day -> new RestResponse.Worked(day.date(), day.venue(), day.call(), day.wrap(),
                        Turnaround.plain(day.worked()), (int) day.worked().toMinutes(),
                        day.overnight(), day.overTwelve(), day.overFourteen()))
                .toList();

        List<RestResponse.Rest> rests = report.rests().stream()
                .map(rest -> {
                    String[] venues = movedFrom.get(rest.to());
                    return new RestResponse.Rest(rest.from(), rest.to(),
                            Turnaround.plain(rest.onPaper()), (int) rest.onPaper().toMinutes(),
                            rest.afterTravel() == null ? null : Turnaround.plain(rest.afterTravel()),
                            rest.afterTravel() == null ? null : (int) rest.afterTravel().toMinutes(),
                            rest.travelTaken() == null ? null : Turnaround.plain(rest.travelTaken()),
                            venues == null ? null : venues[0], venues == null ? null : venues[1],
                            rest.breachesFloor(), rest.underTwelve(), rest.travelBreaks());
                })
                .toList();

        List<RestResponse.Run> runs = report.runs().stream()
                .map(run -> new RestResponse.Run(run.from(), run.to(), run.days(), Turnaround.plain(run.longest())))
                .toList();

        String limitation = report.limitation();
        if (unknown > 0) {
            limitation += " " + unknown + (unknown == 1 ? " overnight move has" : " overnight moves have")
                    + " no route on record, so " + (unknown == 1 ? "that turnaround is" : "those turnarounds are")
                    + " wrap to call only. Open the company moves to have them looked up.";
        }

        return new RestResponse(worked, rests, runs, report.overTwelve(), report.overFourteen(),
                report.breaches(), report.travelBreaks(), known, unknown, report.summary(), limitation);
    }

    private static LocalTime earlier(LocalTime a, LocalTime b) {
        return a.isBefore(b) ? a : b;
    }

    /**
     * The later of two wraps, judged on when each actually falls rather than on the clock face.
     *
     * <p>A wrap at or before its own call is the next morning, so four in the morning is later than
     * eleven at night and comparing the times alone would get it backwards.
     */
    private static LocalTime later(LocalTime wrapA, LocalTime callA, LocalTime wrapB, LocalTime callB) {
        boolean aOvernight = !wrapA.isAfter(callA);
        boolean bOvernight = !wrapB.isAfter(callB);
        if (aOvernight != bOvernight) {
            return aOvernight ? wrapA : wrapB;
        }
        return wrapA.isAfter(wrapB) ? wrapA : wrapB;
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
