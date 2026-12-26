package com.cinescout.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The terms of the cast named; anybody not named keeps theirs. */
public record CastTermsRequest(@NotEmpty @Size(max = 200) List<@NotNull @Valid Person> cast) {

    /** All three null forgets the person's terms. */
    public record Person(
            @NotBlank @Size(max = 100) String name,
            @DecimalMin("0") @Digits(integer = 7, fraction = 2) BigDecimal dayRate,
            LocalDate availableFrom,
            LocalDate availableUntil
    ) {

        @JsonIgnore
        @AssertTrue(message = "availableUntil must not be before availableFrom")
        public boolean isWindowValid() {
            return availableFrom == null || availableUntil == null || !availableUntil.isBefore(availableFrom);
        }
    }
}
