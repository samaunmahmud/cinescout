"""Independent reference for CineScout's tide engine.

Written before the Java, so the Java has a target rather than the reference having to
agree with it afterwards. Three things are checked here:

1. Constituent speeds, derived from Doodson numbers, against the table shipped with
   `utide` (Codiga's UTide, ported to Python), which is not ours.
2. Harmonic synthesis, from first principles, against the Java port.
3. Least-squares harmonic analysis: given a record built from known constituents, the
   fit must return the constituents it was built from, and `utide.solve` must agree.

Run: python3 tools/tide_reference.py            (checks, writes no files)
     python3 tools/tide_reference.py --write    (also rewrites docs/tides/*.json)
"""

import argparse
import json
import math
import os
import sys
from datetime import datetime, timedelta, timezone

DEG = math.pi / 180.0

# Doodson numbers: (tau, s, h, p, N', p1). Source: the `doodson` column of utide's
# constituent table, which this script asserts against.
DOODSON = {
    "M2": (2, 0, 0, 0, 0, 0),
    "S2": (2, 2, -2, 0, 0, 0),
    "N2": (2, -1, 0, 1, 0, 0),
    "K2": (2, 2, 0, 0, 0, 0),
    "K1": (1, 1, 0, 0, 0, 0),
    "O1": (1, -1, 0, 0, 0, 0),
    "P1": (1, 1, -2, 0, 0, 0),
    "Q1": (1, -2, 0, 1, 0, 0),
}
# Shallow-water constituents, as sums of the astronomical ones above.
COMPOUND = {"M4": {"M2": 2}, "MS4": {"M2": 1, "S2": 1}}

ORDER = ["M2", "S2", "N2", "K2", "K1", "O1", "P1", "Q1", "M4", "MS4"]

# Rates of the astronomical longitudes, degrees per mean solar hour.
RATES = {
    "tau": 14.49205212,
    "s": 0.54901650,
    "h": 0.04106864,
    "p": 0.00464183,
    "Np": 0.00220641,
    "p1": 0.00000196,
}


def astro(t):
    """Astronomical longitudes in degrees at `t` (aware UTC datetime).

    Mean elements referred to J2000.0; Meeus, Astronomical Algorithms, 2nd ed., ch. 22 and 47.
    """
    jd = t.timestamp() / 86400.0 + 2440587.5
    T = (jd - 2451545.0) / 36525.0
    s = 218.3164477 + 481267.88123421 * T - 0.0015786 * T * T
    h = 280.46646 + 36000.76983 * T + 0.0003032 * T * T
    p = 83.3532465 + 4069.0137287 * T - 0.01032 * T * T
    N = 125.0445479 - 1934.1362891 * T + 0.0020754 * T * T
    p1 = 282.937348 + 1.71946 * T + 0.00045962 * T * T
    hours = (jd - math.floor(jd - 0.5) - 0.5) * 24.0
    tau = 15.0 * hours + h - s
    return {"tau": tau, "s": s, "h": h, "p": p, "Np": -N, "p1": p1, "N": N}


def speed(name):
    """Constituent speed in degrees per mean solar hour."""
    if name in COMPOUND:
        return sum(n * speed(k) for k, n in COMPOUND[name].items())
    d = DOODSON[name]
    keys = ["tau", "s", "h", "p", "Np", "p1"]
    return sum(c * RATES[k] for c, k in zip(d, keys))


def argument(name, a):
    """Equilibrium argument V in degrees at the time whose longitudes are `a`."""
    if name in COMPOUND:
        return sum(n * argument(k, a) for k, n in COMPOUND[name].items())
    d = DOODSON[name]
    keys = ["tau", "s", "h", "p", "Np", "p1"]
    return sum(c * a[k] for c, k in zip(d, keys))


def nodal(name, N):
    """Nodal amplitude factor f and phase correction u (degrees).

    Schureman's approximations as tabulated for the main constituents; the node N is the
    longitude of the moon's ascending node, which goes round in 18.61 years.
    """
    n = N * DEG
    cos, sin = math.cos, math.sin
    if name in ("M2", "N2"):
        f = 1.0004 - 0.0373 * cos(n) + 0.0002 * cos(2 * n)
        u = -2.14 * sin(n)
    elif name in ("S2", "P1"):
        f, u = 1.0, 0.0
    elif name == "K2":
        f = 1.0241 + 0.2863 * cos(n) + 0.0083 * cos(2 * n) - 0.0015 * cos(3 * n)
        u = -17.74 * sin(n) + 0.68 * sin(2 * n) - 0.04 * sin(3 * n)
    elif name == "K1":
        f = 1.0060 + 0.1150 * cos(n) - 0.0088 * cos(2 * n) + 0.0006 * cos(3 * n)
        u = -8.86 * sin(n) + 0.68 * sin(2 * n) - 0.07 * sin(3 * n)
    elif name in ("O1", "Q1"):
        f = 1.0089 + 0.1871 * cos(n) - 0.0147 * cos(2 * n) + 0.0014 * cos(3 * n)
        u = 10.80 * sin(n) - 1.34 * sin(2 * n) + 0.19 * sin(3 * n)
    elif name == "M4":
        fm, um = nodal("M2", N)
        f, u = fm * fm, 2 * um
    elif name == "MS4":
        fm, um = nodal("M2", N)
        f, u = fm, um
    else:
        raise KeyError(name)
    return f, u


def height(t, z0, consts):
    """Water level at `t` from mean level `z0` and {name: (amplitude, phase g in degrees)}."""
    a = astro(t)
    total = z0
    for name, (amp, g) in consts.items():
        f, u = nodal(name, a["N"])
        total += f * amp * math.cos((argument(name, a) + u - g) * DEG)
    return total


# ---------------------------------------------------------------- analysis

def analyse(times, levels, names):
    """Least-squares fit of `names` to a record. Returns (z0, {name: (amp, g)}).

    The design matrix holds, for each constituent, f*cos(V+u) and f*sin(V+u) at each
    sample, so the fit is linear in the unknowns and has one exact solution.
    """
    import numpy as np

    rows = []
    for t in times:
        a = astro(t)
        row = [1.0]
        for name in names:
            f, u = nodal(name, a["N"])
            th = (argument(name, a) + u) * DEG
            row += [f * math.cos(th), f * math.sin(th)]
        rows.append(row)
    A = np.array(rows)
    coef, *_ = np.linalg.lstsq(A, np.array(levels), rcond=None)
    z0 = coef[0]
    out = {}
    for i, name in enumerate(names):
        c, s = coef[1 + 2 * i], coef[2 + 2 * i]
        out[name] = (math.hypot(c, s), math.degrees(math.atan2(s, c)) % 360.0)
    return z0, out


def extrema(start, hours, z0, consts, step_s=60, refine=20):
    """High and low waters by sampling then bisecting the turn, as the Java does."""
    pts = []
    n = int(hours * 3600 / step_s)
    for i in range(n + 1):
        t = start + timedelta(seconds=i * step_s)
        pts.append((t, height(t, z0, consts)))
    out = []
    for i in range(1, len(pts) - 1):
        a, b, c = pts[i - 1][1], pts[i][1], pts[i + 1][1]
        if b > a and b > c:
            kind = "high"
        elif b < a and b < c:
            kind = "low"
        else:
            continue
        lo, hi = pts[i - 1][0], pts[i + 1][0]
        for _ in range(refine):
            span = (hi - lo).total_seconds() / 4
            m1, m2 = lo + timedelta(seconds=span), hi - timedelta(seconds=span)
            h1, h2 = height(m1, z0, consts), height(m2, z0, consts)
            mid = lo + (hi - lo) / 2
            hm = height(mid, z0, consts)
            if kind == "high":
                best = max([(h1, m1), (hm, mid), (h2, m2)], key=lambda x: x[0])[1]
            else:
                best = min([(h1, m1), (hm, mid), (h2, m2)], key=lambda x: x[0])[1]
            half = (hi - lo) / 4
            lo, hi = best - half, best + half
        tt = lo + (hi - lo) / 2
        out.append({"kind": kind, "time": iso(tt), "level": round(height(tt, z0, consts), 6)})
    return out


def iso(t):
    return t.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


# ---------------------------------------------------------------- checks

# A made-up port. These constants are NOT a real place: no open-licensed set of UK
# harmonic constants was available, so the fixtures prove the maths, not any coastline.
# Amplitudes in metres, phases in degrees, mean level in metres above chart datum.
SYNTHETIC = {
    "M2": (2.4500, 142.30),
    "S2": (0.8200, 191.70),
    "N2": (0.4600, 121.90),
    "K2": (0.2300, 188.40),
    "K1": (0.1300, 169.50),
    "O1": (0.1050, 22.80),
    "P1": (0.0420, 165.10),
    "Q1": (0.0280, 3.40),
    "M4": (0.1800, 46.60),
    "MS4": (0.0900, 92.10),
}
SYNTHETIC_Z0 = 4.1000

FAILURES = []


def check(label, ok, detail=""):
    print(("  ok   " if ok else "  FAIL ") + label + ("  " + detail if detail else ""))
    if not ok:
        FAILURES.append(label)


def check_speeds():
    """Speeds from Doodson numbers against utide's own table."""
    print("Constituent speeds against utide's table (cycles per hour):")
    from utide import ut_constants

    const = ut_constants["const"]
    names = [n.strip() for n in const["name"]]
    for name in ORDER:
        mine = speed(name) / 360.0
        theirs = float(const["freq"][names.index(name)])
        d = abs(mine - theirs)
        check(f"{name:4s} mine={mine:.12f} utide={theirs:.12f}", d < 2e-10, f"diff={d:.2e}")
        if name in DOODSON:
            dd = const["doodson"][names.index(name)]
            same = all(int(x) == y for x, y in zip(dd, DOODSON[name]))
            check(f"{name:4s} Doodson numbers match utide", same, str(list(dd)))


def check_analysis():
    """A record built from known constituents must fit back to those constituents."""
    import numpy as np

    print("\nLeast-squares analysis recovers the constituents it was built from:")
    start = datetime(2026, 3, 1, tzinfo=timezone.utc)
    times = [start + timedelta(minutes=15 * i) for i in range(int(29 * 24 * 4))]
    levels = [height(t, SYNTHETIC_Z0, SYNTHETIC) for t in times]
    z0, got = analyse(times, levels, ORDER)
    check(f"mean level {z0:.6f} vs {SYNTHETIC_Z0}", abs(z0 - SYNTHETIC_Z0) < 1e-6)
    for name in ORDER:
        amp, g = got[name]
        amp0, g0 = SYNTHETIC[name]
        dg = abs((g - g0 + 180) % 360 - 180)
        check(f"{name:4s} amp {amp:.5f} vs {amp0:.5f}, phase {g:.3f} vs {g0:.3f}",
              abs(amp - amp0) < 1e-5 and dg < 1e-3)

    # The same record through utide, which is a different implementation of the same job.
    print("\nSame record through utide.solve (its own conventions, so amplitudes only):")
    import utide

    # utide reads a numpy datetime64 array without any epoch of our choosing, which
    # removes one way for this cross-check to be wrong about the time axis.
    t = np.array([np.datetime64(tt.replace(tzinfo=None), "s") for tt in times])
    sol = utide.solve(t, np.array(levels), lat=51.5, constit=ORDER, method="ols",
                      conf_int="none", trend=False, nodal=True, verbose=False)
    sname = [str(x).strip() for x in sol["name"]]
    for name in ORDER:
        theirs = float(sol["A"][sname.index(name)])
        mine = SYNTHETIC[name][0]
        check(f"{name:4s} utide amp {theirs:.4f} vs built-in {mine:.4f}",
              abs(theirs - mine) < 0.02, f"diff={abs(theirs-mine):.4f}")


def check_noise():
    """With noise on the record the fit should still land close, and say so honestly."""
    import numpy as np

    print("\nFit of a noisy record (sigma = 0.05 m, same seed every run):")
    rng = np.random.default_rng(20261226)
    start = datetime(2026, 3, 1, tzinfo=timezone.utc)
    times = [start + timedelta(minutes=15 * i) for i in range(int(29 * 24 * 4))]
    clean = np.array([height(t, SYNTHETIC_Z0, SYNTHETIC) for t in times])
    noisy = clean + rng.normal(0, 0.05, len(clean))
    z0, got = analyse(times, noisy, ORDER)
    worst = max(abs(got[n][0] - SYNTHETIC[n][0]) for n in ORDER)
    check(f"worst amplitude error {worst*100:.2f} cm", worst < 0.01)
    back = np.array([height(t, z0, {k: got[k] for k in ORDER}) for t in times])
    rms = float(np.sqrt(np.mean((back - clean) ** 2)))
    check(f"rms against the clean signal {rms*100:.2f} cm", rms < 0.02)


def write_fixtures(path):
    start = datetime(2026, 6, 18, tzinfo=timezone.utc)
    series = []
    for i in range(int(48 * 60 / 10) + 1):
        t = start + timedelta(minutes=10 * i)
        series.append({"time": iso(t), "level": round(height(t, SYNTHETIC_Z0, SYNTHETIC), 6)})
    fix = {
        "comment": (
            "Worked example for CineScout's tide engine. The constants below are SYNTHETIC: "
            "they are not any real port. No openly licensed set of UK harmonic constants was "
            "available when this was written, so these fixtures prove the arithmetic and the "
            "astronomy, not any particular coastline."
        ),
        "generated_by": "tools/tide_reference.py",
        "meanLevelMetres": SYNTHETIC_Z0,
        "constituents": [
            {"name": n, "amplitudeMetres": SYNTHETIC[n][0], "phaseDegrees": SYNTHETIC[n][1],
             "speedDegreesPerHour": round(speed(n), 10)}
            for n in ORDER
        ],
        "series": {"startUtc": iso(start), "stepMinutes": 10, "levels": series},
        "extrema": extrema(start, 48, SYNTHETIC_Z0, SYNTHETIC),
    }
    with open(path, "w") as fh:
        json.dump(fix, fh, indent=2)
        fh.write("\n")
    print(f"\nwrote {path}: {len(series)} levels, {len(fix['extrema'])} high/low waters")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--write", action="store_true")
    args = ap.parse_args()
    check_speeds()
    check_analysis()
    check_noise()
    if args.write:
        here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
        write_fixtures(os.path.join(here, "docs", "tides", "worked-example.json"))
    print()
    if FAILURES:
        print(f"{len(FAILURES)} check(s) failed")
        return 1
    print("all checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
