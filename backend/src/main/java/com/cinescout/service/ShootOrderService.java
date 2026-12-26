package com.cinescout.service;

import com.cinescout.domain.ActivityTarget;
import com.cinescout.domain.ActivityVerb;
import com.cinescout.domain.AvailabilityState;
import com.cinescout.domain.CastTerms;
import com.cinescout.domain.Location;
import com.cinescout.domain.LocationStatus;
import com.cinescout.domain.Project;
import com.cinescout.domain.ProjectRole;
import com.cinescout.domain.Scene;
import com.cinescout.domain.VenueAvailability;
import com.cinescout.dto.CastTermsRequest;
import com.cinescout.dto.MoveScenesRequest;
import com.cinescout.dto.MoveScenesRequest.Dates;
import com.cinescout.dto.MoveScenesRequest.Move;
import com.cinescout.dto.ShootOrderResponse;
import com.cinescout.dto.ShootOrderResponse.Measure;
import com.cinescout.dto.ShootOrderResponse.SceneOnDay;
import com.cinescout.logistics.shootorder.ShootPlan;
import com.cinescout.logistics.shootorder.ShootPlan.Broken;
import com.cinescout.logistics.shootorder.ShootPlan.Options;
import com.cinescout.logistics.shootorder.ShootPlan.Plan;
import com.cinescout.logistics.shootorder.ShootPlan.SceneWork;
import com.cinescout.logistics.shootorder.ShootPlan.Terms;
import com.cinescout.logistics.shootorder.ShootPlan.VenueDay;
import com.cinescout.persistence.BlockingTransactions;
import com.cinescout.repository.CastTermsRepository;
import com.cinescout.repository.LocationRepository;
import com.cinescout.repository.SceneRepository;
import com.cinescout.repository.VenueAvailabilityRepository;
import com.cinescout.script.ScriptCharacters;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Asks {@link ShootPlan} for the shooting order that keeps the cast waiting least, and puts an order into effect.
 * Gathering and wording only: every sum and every rule is in {@code ShootPlan}, which has no database in it.
 */
@Service
public class ShootOrderService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final int MINOR_DIGITS = 2;

    private final SceneRepository scenes;
    private final LocationRepository locations;
    private final VenueAvailabilityRepository availability;
    private final CastTermsRepository terms;
    private final ProjectAccess access;
    private final ActivityLog activity;
    private final BlockingTransactions db;

    public ShootOrderService(SceneRepository scenes, LocationRepository locations, VenueAvailabilityRepository availability,
                             CastTermsRepository terms, ProjectAccess access, ActivityLog activity, BlockingTransactions db) {
        this.scenes = scenes;
        this.locations = locations;
        this.availability = availability;
        this.terms = terms;
        this.access = access;
        this.activity = activity;
        this.db = db;
    }

    /** Everything the plan needs, read in one transaction so the thinking can happen outside it. */
    private record Gathered(String currency, Map<UUID, Dated> dated, Map<String, Terms> terms, List<Location> venues, List<VenueDay> venueDays) {
    }

    /** A scene's work with what the answer has to say about it; {@code dates} are as stored, where either may be missing. */
    private record Dated(SceneWork work, SceneOnDay label, Dates dates) {
    }

    public Mono<ShootOrderResponse> order(UUID userId, UUID projectId, Options options) {
        return db.call(() -> gather(userId, projectId))
                // Up to half a second of arithmetic: off the event loop, and not while holding a database connection.
                .publishOn(Schedulers.boundedElastic())
                .map(gathered -> respond(gathered, ShootPlan.plan(gathered.dated().values().stream().map(Dated::work).toList(),
                        gathered.terms(), gathered.venueDays(), options)));
    }

    private Gathered gather(UUID userId, UUID projectId) {
        Project project = access.project(userId, projectId, ProjectRole.VIEWER);
        Map<UUID, List<Location>> confirmed = locations
                .findVisibleByProjectAndStatus(projectId, userId, LocationStatus.CONFIRMED, Pageable.unpaged())
                .stream().collect(Collectors.groupingBy(location -> location.getScene().getId()));

        List<Location> venues = new ArrayList<>();
        Map<UUID, Dated> dated = new LinkedHashMap<>();
        for (Scene scene : scenes.findVisibleByProject(projectId, userId, Pageable.unpaged()).getContent()) {
            LocalDate start = scene.getShootDateStart() != null ? scene.getShootDateStart() : scene.getShootDateEnd();
            if (start == null) {
                continue;
            }
            LocalDate end = scene.getShootDateEnd() != null ? scene.getShootDateEnd() : start;
            List<Integer> places = confirmed.getOrDefault(scene.getId(), List.of()).stream().map(venue -> placeOf(venue, venues)).distinct().toList();
            dated.put(scene.getId(), new Dated(
                    new SceneWork(scene.getId(), start, end, ScriptCharacters.in(scene.getSourceText()), places, scene.getCallTime(), scene.getWrapTime()),
                    new SceneOnDay(scene.getId(), scene.getSceneNumber(), scene.getTitle()),
                    new Dates(scene.getShootDateStart(), scene.getShootDateEnd())));
        }

        List<VenueDay> venueDays = new ArrayList<>();
        for (VenueAvailability day : availability.findByProject(projectId)) {
            // A pencil is a question, not a promise, so it neither fixes a day nor rules one out.
            if (day.getState() == AvailabilityState.PENCILLED) {
                continue;
            }
            for (int place = 0; place < venues.size(); place++) {
                if (samePlace(venues.get(place), day.getLocation())) {
                    venueDays.add(new VenueDay(place, day.getDay(), day.getState() != AvailabilityState.UNAVAILABLE));
                }
            }
        }
        Map<String, Terms> agreed = new HashMap<>();
        for (CastTerms person : terms.findByProject(projectId)) {
            agreed.put(person.getName(), new Terms(minor(person.getDayRate()), person.getAvailableFrom(), person.getAvailableUntil()));
        }
        return new Gathered(project.getBudgetCurrency(), dated, agreed, venues, venueDays);
    }

    /** One number for one place: each scene keeps its own copy of a venue, so they are matched as the clashes are. */
    private static int placeOf(Location venue, List<Location> venues) {
        for (int place = 0; place < venues.size(); place++) {
            if (samePlace(venues.get(place), venue)) {
                return place;
            }
        }
        venues.add(venue);
        return venues.size() - 1;
    }

    private static boolean samePlace(Location a, Location b) {
        return a.getId().equals(b.getId()) || ScheduleConflicts.sameVenue(a, b);
    }

    private static ShootOrderResponse respond(Gathered gathered, Plan plan) {
        boolean money = plan.inMoney();
        BigDecimal venueRule = plan.costApart() == null || plan.costThen() == null ? null : amount(plan.costThen() - plan.costApart(), money);
        return new ShootOrderResponse(plan.status(), money ? Measure.MONEY : Measure.DAYS, gathered.currency(),
                amount(plan.costNow(), money), amount(plan.costThen(), money), amount(plan.floor(), money), venueRule,
                plan.brokenNow().stream().map(broken -> sentence(broken, gathered.venues())).toList(),
                plan.days().stream().map(day -> new ShootOrderResponse.Day(day.date(),
                        day.scenes().stream().map(id -> gathered.dated().get(id).label()).toList(), day.cast(), day.takesFrom(), day.fixed())).toList(),
                plan.cast().stream().map(ShootOrderService::person).toList(),
                plan.moves().stream().map(move -> move(gathered.dated().get(move.scene()), move)).toList(),
                plan.withoutTimes());
    }

    private static ShootOrderResponse.Person person(ShootPlan.Person person) {
        Terms agreed = person.terms() == null ? new Terms(null, null, null) : person.terms();
        return new ShootOrderResponse.Person(person.name(), amount(agreed.dayRate(), true), agreed.from(), agreed.until(),
                person.works(), person.waitsNow(), person.waitsThen(), person.mayWait());
    }

    /** A scene with only a first or only a last day keeps it that way. */
    private static Move move(Dated scene, ShootPlan.Move move) {
        return new Move(move.scene(), scene.dates(), new Dates(scene.dates().start() == null ? null : move.start(),
                scene.dates().end() == null ? null : move.end()));
    }

    private static String sentence(Broken broken, List<Location> venues) {
        String venue = broken.venue() == null ? null : venues.get(broken.venue()).getName();
        return switch (broken.rule()) {
            case CAST_AWAY -> "%s is scheduled on %s, outside the dates they can work.".formatted(broken.who(), DAY.format(broken.date()));
            case VENUE_UNAVAILABLE -> "%s is marked unavailable on %s.".formatted(venue, DAY.format(broken.date()));
            case SHORT_REST -> "The call on %s comes less than ten hours after the wrap before it.".formatted(DAY.format(broken.date()));
            case VENUE_SPLIT -> "The unit leaves %s and comes back to it.".formatted(venue);
        };
    }

    private static Long minor(BigDecimal amount) {
        return amount == null ? null : amount.movePointRight(MINOR_DIGITS).longValueExact();
    }

    private static BigDecimal amount(Long value, boolean money) {
        return value == null ? null : BigDecimal.valueOf(value, money ? MINOR_DIGITS : 0);
    }

    /** Sets the terms of the cast named and leaves everybody else's alone. */
    public Mono<Void> setTerms(UUID userId, UUID projectId, CastTermsRequest request) {
        return db.run(() -> {
            Project project = access.project(userId, projectId, ProjectRole.EDITOR);
            Map<String, CastTerms> known = terms.findByProject(projectId).stream().collect(Collectors.toMap(CastTerms::getName, person -> person));
            for (CastTermsRequest.Person person : request.cast()) {
                String name = person.name().strip();
                boolean forgotten = person.dayRate() == null && person.availableFrom() == null && person.availableUntil() == null;
                if (forgotten) {
                    CastTerms old = known.remove(name);
                    if (old != null) {
                        terms.delete(old);
                        terms.flush();
                    }
                    continue;
                }
                CastTerms agreed = known.computeIfAbsent(name, unknown -> new CastTerms(project, unknown));
                agreed.set(person.dayRate(), person.availableFrom(), person.availableUntil());
                terms.save(agreed);
            }
        });
    }

    /**
     * Gives scenes new dates, all or none. Each names the dates it is moving from: if anybody has changed one since, the
     * whole lot is refused, because the order was worked out from a schedule that no longer exists.
     */
    public Mono<Void> move(UUID userId, UUID projectId, MoveScenesRequest request) {
        return db.run(() -> {
            Project project = access.project(userId, projectId, ProjectRole.EDITOR);
            Map<UUID, Scene> known = scenes.findVisibleByProject(projectId, userId, Pageable.unpaged()).stream()
                    .collect(Collectors.toMap(Scene::getId, scene -> scene));
            for (Move move : request.moves()) {
                Scene scene = known.get(move.sceneId());
                if (scene == null) {
                    throw new NotFoundException("Scene", move.sceneId());
                }
                if (!Objects.equals(scene.getShootDateStart(), move.from().start()) || !Objects.equals(scene.getShootDateEnd(), move.from().end())) {
                    throw new ConflictException("The schedule has changed since this order was worked out. Work it out again.");
                }
                activity.record(project, userId, ActivityVerb.SHOOT_DATES_CHANGED, ActivityTarget.SCENE, scene.getId(),
                        ActivityLog.facts("scene", scene.getTitle(), "fromStart", text(move.from().start()), "fromEnd", text(move.from().end()),
                                "toStart", text(move.to().start()), "toEnd", text(move.to().end())));
                scene.setShootDateStart(move.to().start());
                scene.setShootDateEnd(move.to().end());
                scenes.save(scene);
            }
        });
    }

    private static String text(LocalDate date) {
        return date == null ? null : date.toString();
    }
}
