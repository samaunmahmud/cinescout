package com.cinescout.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What one speaking part costs a day, in the project's currency, and when whoever plays it can work. */
@Entity
@Table(name = "cast_terms")
public class CastTerms extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, updatable = false)
    private Project project;

    /** The part, as the script writes it. */
    @Column(nullable = false, updatable = false)
    private String name;

    /** Null until it is known, which is not the same as nothing. */
    @Column(name = "day_rate", precision = 12, scale = 2)
    private BigDecimal dayRate;

    @Column(name = "available_from")
    private LocalDate availableFrom;

    @Column(name = "available_until")
    private LocalDate availableUntil;

    protected CastTerms() {
    }

    public CastTerms(Project project, String name) {
        this.project = project;
        this.name = name;
    }

    public String getName() { return name; }
    public BigDecimal getDayRate() { return dayRate; }
    public LocalDate getAvailableFrom() { return availableFrom; }
    public LocalDate getAvailableUntil() { return availableUntil; }

    public void set(BigDecimal dayRate, LocalDate availableFrom, LocalDate availableUntil) {
        this.dayRate = dayRate;
        this.availableFrom = availableFrom;
        this.availableUntil = availableUntil;
    }
}
