package com.cinescout.logistics.tides;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Works out a place's harmonic constants from a record of its water levels.
 *
 * <p>This is the half of tide prediction that cannot be done from astronomy. The speeds are fixed
 * by the sky, so for each constituent the only unknowns are how far the water swings and when the
 * swing peaks. Writing the level as a sum of {@code cos} and {@code sin} at each known speed makes
 * the problem linear in those unknowns, and a least-squares fit has one exact answer:
 * <pre>
 *   level(t) = Z0 + sum over k of  f_k*cos(V_k+u_k)*a_k + f_k*sin(V_k+u_k)*b_k
 *   amplitude = hypot(a, b)      phase g = atan2(b, a)
 * </pre>
 *
 * <p><strong>How long a record you need.</strong> Two constituents can only be told apart if the
 * record is long enough for them to drift a full cycle out of step: the Rayleigh criterion. The
 * closest pair here is S2 and K2, 0.0002 cycles per hour apart, which needs about 182 days. Asking
 * for both from a month of data gives a confident-looking answer that has split one signal in two,
 * so {@link #separable} says which constituents a record of a given length can honestly carry, and
 * {@link #fit} refuses a request for ones it cannot.
 *
 * <p>Dependency-free, including the solver, so it runs under {@code javac} with nothing installed.
 */
public final class TideAnalysis {

    /** Rayleigh: a record must span this many cycles of the difference between two speeds. */
    private static final double RAYLEIGH_CYCLES = 1.0;

    private TideAnalysis() {
    }

    /** One water level reading. */
    public record Reading(Instant at, double levelMetres) {
    }

    /**
     * Ties a constituent too close in speed to be separated to one that can be, so a short record
     * can still allow for it. The minor constituent is not fitted; it is assumed to be
     * {@code amplitudeRatio} times the major one, lagging it by {@code phaseLagDegrees}.
     *
     * <p>This is the standard treatment of a short record, and the ratios used are those of the
     * equilibrium tide, so they are a property of the astronomy rather than of any one coast. They
     * are an assumption all the same, and not a free one: measured on the worked example, assuming
     * no lag beats leaving the pair out while the real lag is under about 40 degrees, breaks even
     * near 60, and costs accuracy by 90. That is why {@link #EQUILIBRIUM_INFERENCES} is offered
     * rather than applied by default, and why a caller holding the local constants should pass
     * their own ratios instead.
     */
    public record Inference(Constituent minor, Constituent major,
                            double amplitudeRatio, double phaseLagDegrees) {
    }

    /**
     * The two pairs a record shorter than 182.6 days cannot separate, with the ratios the
     * equilibrium tide gives them: K2 against S2, and P1 against K1.
     */
    public static final List<Inference> EQUILIBRIUM_INFERENCES = List.of(
            new Inference(Constituent.K2, Constituent.S2, 0.272, 0.0),
            new Inference(Constituent.P1, Constituent.K1, 0.331, 0.0));

    /**
     * Fits {@code wanted} to {@code readings}.
     *
     * @throws IllegalArgumentException if the record is too short to separate the constituents
     *                                  asked for, or has fewer readings than unknowns
     */
    public static TideStation fit(List<Reading> readings, List<Constituent> wanted) {
        return fit(readings, wanted, List.of());
    }

    /**
     * Fits {@code wanted} to {@code readings}, carrying the inferred constituents along with the
     * ones they are tied to. An inference whose major constituent is not being fitted is refused,
     * because there would be nothing to tie it to.
     *
     * @throws IllegalArgumentException if the record is too short to separate the constituents
     *                                  asked for, or has fewer readings than unknowns
     */
    public static TideStation fit(List<Reading> readings, List<Constituent> wanted,
                                  List<Inference> inferences) {
        if (readings == null || wanted == null || wanted.isEmpty() || inferences == null) {
            throw new IllegalArgumentException("need readings and at least one constituent");
        }
        for (Inference inf : inferences) {
            if (!wanted.contains(inf.major())) {
                throw new IllegalArgumentException(
                        inf.minor() + " is inferred from " + inf.major() + ", which is not being fitted");
            }
            if (wanted.contains(inf.minor())) {
                throw new IllegalArgumentException(
                        inf.minor() + " cannot be both fitted and inferred");
            }
        }
        int unknowns = 1 + 2 * wanted.size();
        if (readings.size() < unknowns) {
            throw new IllegalArgumentException(
                    "need at least " + unknowns + " readings for " + wanted.size()
                            + " constituents, got " + readings.size());
        }
        Duration span = Duration.between(readings.get(0).at(), readings.get(readings.size() - 1).at());
        List<Constituent> ok = separable(span, wanted);
        if (ok.size() != wanted.size()) {
            List<Constituent> dropped = new ArrayList<>(wanted);
            dropped.removeAll(ok);
            throw new IllegalArgumentException(
                    "a record of " + span.toDays() + " days cannot separate " + dropped
                            + "; it spans too few cycles of their difference in speed");
        }

        // Normal equations: (A'A) x = A'y, built a row at a time so the whole design matrix is
        // never held. With 21 unknowns this is small and well behaved.
        double[][] ata = new double[unknowns][unknowns];
        double[] aty = new double[unknowns];
        double[] row = new double[unknowns];
        for (Reading r : readings) {
            TideAstronomy.Angles a = TideAstronomy.angles(r.at());
            row[0] = 1.0;
            for (int k = 0; k < wanted.size(); k++) {
                Constituent c = wanted.get(k);
                TideAstronomy.Nodal nodal = TideAstronomy.nodal(c, a.node());
                double theta = Math.toRadians(TideAstronomy.argumentDegrees(c, a) + nodal.u());
                double cos = nodal.f() * Math.cos(theta);
                double sin = nodal.f() * Math.sin(theta);
                // An inferred constituent rides on its major one's two unknowns rather than
                // getting its own, which is what lets a short record allow for it at all.
                for (Inference inf : inferences) {
                    if (inf.major() != c) {
                        continue;
                    }
                    TideAstronomy.Nodal mn = TideAstronomy.nodal(inf.minor(), a.node());
                    double mt = Math.toRadians(TideAstronomy.argumentDegrees(inf.minor(), a)
                            + mn.u() - inf.phaseLagDegrees());
                    cos += inf.amplitudeRatio() * mn.f() * Math.cos(mt);
                    sin += inf.amplitudeRatio() * mn.f() * Math.sin(mt);
                }
                row[1 + 2 * k] = cos;
                row[2 + 2 * k] = sin;
            }
            for (int i = 0; i < unknowns; i++) {
                aty[i] += row[i] * r.levelMetres();
                for (int j = i; j < unknowns; j++) {
                    ata[i][j] += row[i] * row[j];
                }
            }
        }
        for (int i = 0; i < unknowns; i++) {
            for (int j = 0; j < i; j++) {
                ata[i][j] = ata[j][i];
            }
        }

        double[] x = solve(ata, aty);
        Map<Constituent, TideStation.Harmonic> harmonics = new EnumMap<>(Constituent.class);
        for (int k = 0; k < wanted.size(); k++) {
            double cos = x[1 + 2 * k];
            double sin = x[2 + 2 * k];
            double phase = Math.toDegrees(Math.atan2(sin, cos));
            harmonics.put(wanted.get(k),
                    new TideStation.Harmonic(Math.hypot(cos, sin), (phase % 360 + 360) % 360));
        }
        for (Inference inf : inferences) {
            TideStation.Harmonic major = harmonics.get(inf.major());
            harmonics.put(inf.minor(), new TideStation.Harmonic(
                    major.amplitudeMetres() * inf.amplitudeRatio(),
                    (major.phaseDegrees() + inf.phaseLagDegrees()) % 360));
        }
        return new TideStation(x[0], harmonics);
    }

    /**
     * Which of {@code wanted} a record spanning {@code span} can tell apart, strongest first.
     * A constituent is kept only if it is far enough in speed from every constituent already kept.
     */
    public static List<Constituent> separable(Duration span, List<Constituent> wanted) {
        double hours = span.getSeconds() / 3600.0;
        List<Constituent> kept = new ArrayList<>();
        for (Constituent c : wanted) {
            double speed = TideAstronomy.speedDegreesPerHour(c);
            boolean clear = true;
            for (Constituent other : kept) {
                double gap = Math.abs(speed - TideAstronomy.speedDegreesPerHour(other));
                if (gap * hours < RAYLEIGH_CYCLES * 360.0) {
                    clear = false;
                    break;
                }
            }
            if (clear) {
                kept.add(c);
            }
        }
        return List.copyOf(kept);
    }

    /** The shortest record, in days, that can separate every one of {@code wanted}. */
    public static double daysNeededFor(List<Constituent> wanted) {
        double worst = 0;
        for (int i = 0; i < wanted.size(); i++) {
            for (int j = i + 1; j < wanted.size(); j++) {
                double gap = Math.abs(TideAstronomy.speedDegreesPerHour(wanted.get(i))
                        - TideAstronomy.speedDegreesPerHour(wanted.get(j)));
                if (gap > 0) {
                    worst = Math.max(worst, 360.0 / gap / 24.0);
                }
            }
        }
        return worst;
    }

    /** Gaussian elimination with partial pivoting. The matrix is overwritten. */
    private static double[] solve(double[][] m, double[] b) {
        int n = b.length;
        double[] y = b.clone();
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++) {
                if (Math.abs(m[r][col]) > Math.abs(m[pivot][col])) {
                    pivot = r;
                }
            }
            if (Math.abs(m[pivot][col]) < 1e-12) {
                throw new IllegalArgumentException(
                        "the readings do not pin down every constituent; the fit has no one answer");
            }
            double[] swap = m[col];
            m[col] = m[pivot];
            m[pivot] = swap;
            double t = y[col];
            y[col] = y[pivot];
            y[pivot] = t;
            for (int r = col + 1; r < n; r++) {
                double factor = m[r][col] / m[col][col];
                if (factor == 0) {
                    continue;
                }
                for (int c = col; c < n; c++) {
                    m[r][c] -= factor * m[col][c];
                }
                y[r] -= factor * y[col];
            }
        }
        double[] x = new double[n];
        for (int r = n - 1; r >= 0; r--) {
            double sum = y[r];
            for (int c = r + 1; c < n; c++) {
                sum -= m[r][c] * x[c];
            }
            x[r] = sum / m[r][r];
        }
        return x;
    }
}
