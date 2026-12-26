package com.cinescout.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Several scenes given new dates at once: all of them move or none does. */
public record MoveScenesRequest(@NotEmpty @Size(max = 500) List<@NotNull @Valid Move> moves) {

    /** @param from the dates the scene is expected to have now, so that a plan made from an old schedule is refused */
    public record Move(@NotNull UUID sceneId, @NotNull @Valid Dates from, @NotNull @Valid Dates to) {
    }

    /** Either may be null, as on the scene itself. */
    public record Dates(LocalDate start, LocalDate end) {

        @JsonIgnore
        @AssertTrue(message = "end must not be before start")
        public boolean isWindowValid() {
            return start == null || end == null || !end.isBefore(start);
        }
    }
}
