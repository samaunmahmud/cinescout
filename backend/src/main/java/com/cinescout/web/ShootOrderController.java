package com.cinescout.web;

import com.cinescout.dto.CastTermsRequest;
import com.cinescout.dto.MoveScenesRequest;
import com.cinescout.dto.ShootOrderResponse;
import com.cinescout.logistics.shootorder.ShootPlan.Options;
import com.cinescout.security.AuthenticatedUser;
import com.cinescout.service.ShootOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects/{projectId}")
@Tag(name = "Shooting order", description = "Which day's work goes on which date, so the cast are paid least for waiting.")
class ShootOrderController {

    private final ShootOrderService orders;

    ShootOrderController(ShootOrderService orders) {
        this.orders = orders;
    }

    @Operation(summary = "Work out the cheapest order to shoot in",
            description = "Moves whole shoot days among the dates the shoot already has so that the cast spend the fewest paid days waiting "
                    + "between their first and last. Keeps to the dates each of the cast can work, venues' unavailable days, ten hours between "
                    + "a wrap and the next day's call, and any day whose venue is held or booked. Exact for up to 20 days that can move "
                    + "separately (status BEST); past that it is the best found, with a floor no order can beat. Changes nothing.")
    @GetMapping("/schedule/order")
    Mono<ShootOrderResponse> order(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID projectId,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) Set<LocalDate> keep,
                                   @RequestParam(defaultValue = "true") boolean venuesTogether,
                                   @RequestParam(defaultValue = "false") boolean payDaysOff) {
        return orders.order(user.id(), projectId, new Options(keep == null ? Set.of() : keep, venuesTogether, payDaysOff));
    }

    @Operation(summary = "Give several scenes new dates at once",
            description = "All of them move or none does. Each move names the dates it expects the scene to have now; 409 when any has changed "
                    + "since. Sent back with from and to swapped, it undoes itself.")
    @PostMapping("/schedule/dates")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> move(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID projectId, @Valid @RequestBody MoveScenesRequest request) {
        return orders.move(user.id(), projectId, request);
    }

    @Operation(summary = "Set what the cast are paid a day and when they can work",
            description = "For the cast named; the rest keep theirs. Everything null forgets a person's terms. In the project's budget currency.")
    @PutMapping("/cast-terms")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    Mono<Void> terms(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID projectId, @Valid @RequestBody CastTermsRequest request) {
        return orders.setTerms(user.id(), projectId, request);
    }
}
