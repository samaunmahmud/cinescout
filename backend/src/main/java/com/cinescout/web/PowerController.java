package com.cinescout.web;

import com.cinescout.dto.PowerPlanRequest;
import com.cinescout.logistics.power.PowerCalculator;
import com.cinescout.logistics.power.PowerLoad;
import com.cinescout.logistics.power.PowerPlan;
import com.cinescout.logistics.power.PowerSupply;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@Tag(name = "Logistics")
class PowerController {

    @Operation(summary = "Work out whether a venue's supply carries a lighting load",
            description = "Arithmetic only: no service is called and nothing is stored. A load running three hours "
                    + "or more is sized at 125% under NEC 210.20(A), which is the same as keeping a breaker at 80% "
                    + "of its rating. The NEC is cited only for North American voltages; elsewhere the same 80% "
                    + "figure is applied as a production margin and the answer says so. A planning estimate, not an "
                    + "electrical design.")
    @ApiResponse(responseCode = "400", description = "The supply or a load is outside the ranges the fields allow")
    @PostMapping("/api/power/plan")
    Mono<PowerPlan> plan(@Valid @RequestBody PowerPlanRequest request) {
        List<PowerLoad> loads = request.loads().stream()
                .map(load -> new PowerLoad(load.name(), load.watts(), load.quantity(), load.continuous()))
                .toList();
        PowerSupply supply = new PowerSupply(request.volts(), request.circuitAmps(), request.circuitCount());
        return Mono.just(PowerCalculator.plan(loads, supply));
    }
}
