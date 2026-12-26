package com.cinescout.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

@Entity
@Table(name = "projects")
public class Project extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    /** The project's one OWNER member, kept in step with project_members when ownership is handed over. */
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false)
    private String title;

    private String description;

    /** Free-text region scouting searches in, e.g. "Brooklyn, New York"; null until set. */
    @Column(name = "location_area")
    private String locationArea;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectStatus status = ProjectStatus.ACTIVE;

    /** The token of the project's shared call sheet link; null while it is not shared. */
    @Column(name = "call_sheet_token")
    private String callSheetToken;

    /** The scouting filters a run keeps to unless it brings its own; null until set. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "scout_filters")
    private ScoutFilters scoutFilters;

    /** How many days a sent outreach email may go unanswered before it is flagged for a follow-up. */
    @Column(name = "follow_up_days", nullable = false)
    private int followUpDays = 5;

    /** The chance of rain, in percent, from which the weather watch raises an alert on a shoot day. */
    @Column(name = "rain_alert_percent", nullable = false)
    private int rainAlertPercent = 60;

    /** The highest wind speed, in km/h, from which the weather watch raises an alert on a shoot day. */
    @Column(name = "wind_alert_kmh", nullable = false)
    private int windAlertKmh = 40;
    @Column(name = "aerial_aircraft")
    private String aerialAircraft;
    @Column(name = "aerial_in_flight_kmh")
    private Integer aerialInFlightKmh;
    @Column(name = "aerial_takeoff_kmh")
    private Integer aerialTakeoffKmh;
    @Column(name = "aerial_height_m")
    private Integer aerialHeightM;

    /** What the production may spend, in {@code budgetCurrency}; null until set. */
    @Column(name = "budget_total", precision = 12, scale = 2)
    private BigDecimal budgetTotal;

    /** ISO 4217, upper case. */
    @Column(name = "budget_currency", nullable = false)
    private String budgetCurrency = "GBP";

    protected Project() {
    }

    public Project(User owner, String title, String description) {
        this.owner = owner;
        this.title = title;
        this.description = description;
    }

    public User getOwner() { return owner; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getLocationArea() { return locationArea; }
    public ProjectStatus getStatus() { return status; }
    public String getCallSheetToken() { return callSheetToken; }
    public ScoutFilters getScoutFilters() { return scoutFilters; }
    public int getFollowUpDays() { return followUpDays; }
    public BigDecimal getBudgetTotal() { return budgetTotal; }
    public String getBudgetCurrency() { return budgetCurrency; }

    public void setTitle(String title) { this.title = title; }
    public void setBudgetTotal(BigDecimal budgetTotal) { this.budgetTotal = budgetTotal; }
    public void setBudgetCurrency(String budgetCurrency) { this.budgetCurrency = budgetCurrency; }
    public void setCallSheetToken(String callSheetToken) { this.callSheetToken = callSheetToken; }
    public void setScoutFilters(ScoutFilters scoutFilters) { this.scoutFilters = scoutFilters; }
    public void setFollowUpDays(int followUpDays) { this.followUpDays = followUpDays; }
    public int getRainAlertPercent() { return rainAlertPercent; }
    public void setRainAlertPercent(int rainAlertPercent) { this.rainAlertPercent = rainAlertPercent; }
    public int getWindAlertKmh() { return windAlertKmh; }
    public void setWindAlertKmh(int windAlertKmh) { this.windAlertKmh = windAlertKmh; }
    public String getAerialAircraft() { return aerialAircraft; }
    public void setAerialAircraft(String aerialAircraft) {
        this.aerialAircraft = aerialAircraft == null || aerialAircraft.isBlank() ? null : aerialAircraft.strip();
    }
    public Integer getAerialInFlightKmh() { return aerialInFlightKmh; }
    public void setAerialInFlightKmh(Integer aerialInFlightKmh) { this.aerialInFlightKmh = aerialInFlightKmh; }
    public Integer getAerialTakeoffKmh() { return aerialTakeoffKmh; }
    public void setAerialTakeoffKmh(Integer aerialTakeoffKmh) { this.aerialTakeoffKmh = aerialTakeoffKmh; }
    public Integer getAerialHeightM() { return aerialHeightM; }
    public void setAerialHeightM(Integer aerialHeightM) { this.aerialHeightM = aerialHeightM; }

    /** Whether this production has described an aerial unit, so its venues get an aerial section. */
    public boolean hasAerialUnit() {
        return aerialInFlightKmh != null && aerialTakeoffKmh != null && aerialHeightM != null;
    }
    public void setDescription(String description) { this.description = description; }

    /** Blank means "not set": it is stored as null, which the database constraint requires. */
    public void setLocationArea(String locationArea) {
        this.locationArea = locationArea == null || locationArea.isBlank() ? null : locationArea.strip();
    }

    public void setStatus(ProjectStatus status) { this.status = status; }
    public void setOwner(User owner) { this.owner = owner; }
}
