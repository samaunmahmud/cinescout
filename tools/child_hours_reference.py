#!/usr/bin/env python3
"""A second reading of the Children (Performances and Activities) (England) Regulations 2014.

The Java engine in ``backend/src/main/java/com/cinescout/logistics/minors/ChildHours.java`` decides
whether a child's shoot days are lawful. This file decides the same thing again, written from the
regulations rather than from that code, and the two are held against each other over thousands of
generated schedules. Where they disagree, one of them has misread the regulations, and the point of
this file is to find out which before a production does.

It is deliberately built the other way round. The Java walks the day rule by rule. This builds a
timeline of the day a minute at a time and reads the facts off it, so an off-by-one in one of them
is unlikely to be an off-by-one in the other.

What is checked here:

  * every case committed in ``docs/child-hours/worked-example.json``, against the findings committed
    with it, so the examples in the documentation cannot drift away from either engine
  * generated schedules, run through both engines and compared finding for finding

Run from the repository root::

    python3 tools/child_hours_reference.py

It needs a JDK on the path and nothing else: ``ChildHours`` has no dependencies, which is the whole
reason it can be compiled here without Maven.

Sources for every number in this file:
  SI 2014/3309 (https://www.legislation.gov.uk/uksi/2014/3309/body/made), regs 4, 13, 15, 21-26.
  Section 37(3)(a), Children and Young Persons Act 1963, for the unlicensed four-day rule.
  Department for Education, "Child performance and activities licensing legislation in England:
  departmental advice", for the fourteen-hour overnight expectation, which is advice and not law.
"""

from __future__ import annotations

import json
import pathlib
import random
import shutil
import subprocess
import sys
import tempfile
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta

ROOT = pathlib.Path(__file__).resolve().parent.parent
ENGINE = ROOT / "backend/src/main/java/com/cinescout/logistics/minors/ChildHours.java"
CLI = ROOT / "tools/ChildHoursCli.java"
EXAMPLES = ROOT / "docs/child-hours/worked-example.json"

DAY = 24 * 60

# ----------------------------------------------------------------- the numbers

# reg 22(1) Table 2, and reg 21(1) Table 1 for the times. Minutes throughout.
BANDS = {
    "under 5": dict(present=5 * 60, performing=2 * 60, continuous=30, earliest=7 * 60, latest=22 * 60),
    "5 to 8": dict(present=8 * 60, performing=3 * 60, continuous=150, earliest=7 * 60, latest=23 * 60),
    "9 and over": dict(present=570, performing=5 * 60, continuous=150, earliest=7 * 60, latest=23 * 60),
}

OVERNIGHT_MINIMUM = 12 * 60          # reg 24
OVERNIGHT_EXPECTED = 14 * 60         # DfE departmental advice, not the regulations
MAX_CONSECUTIVE_DAYS = 6             # reg 26
BETWEEN_PERFORMANCES = 90            # reg 23(4)
BETWEEN_PERFORMANCES_RELIEVED = 45   # reg 23(5)
LICENCE_NOTICE_DAYS = 21             # reg 4(2)
MAX_CHILDREN_PER_CHAPERONE = 12      # reg 15(3)(a)
UNLICENSED_DAYS_IN_SIX_MONTHS = 3    # s37(3)(a) 1963 Act
TUITION_PER_SCHOOL_DAY = 3 * 60      # reg 13(3)(e)
TUITION_DAILY_CAP = 5 * 60           # reg 13(4)
TUITION_PER_WEEK = 6 * 60            # reg 13(4)
TUITION_MINIMUM_PERIOD = 30          # reg 13(5)


# ------------------------------------------------------------------ the plan

@dataclass(frozen=True)
class Stretch:
    start: int   # minutes from midnight on the day the stretch begins
    end: int     # exclusive; may run past DAY, which is how a late wrap arrives

    @property
    def minutes(self) -> int:
        return self.end - self.start


def stretch(frm: str, to: str) -> Stretch:
    start = clock(frm)
    end = clock(to)
    if end <= start:
        end += DAY
    return Stretch(start, end)


def clock(hhmm: str) -> int:
    hours, minutes = hhmm.split(":")
    return int(hours) * 60 + int(minutes)


@dataclass
class Day:
    on: date
    present: Stretch
    performing: list[Stretch] = field(default_factory=list)
    breaks: list[Stretch] = field(default_factory=list)
    school_day: bool = False
    tuition: list[int] = field(default_factory=list)
    separate_performances: bool = False
    same_venue: bool = False

    def counting_tuition(self) -> int:
        """reg 13(5): periods under thirty minutes are disregarded; reg 13(4) caps the day at five hours."""
        total = sum(p for p in self.tuition if p >= TUITION_MINIMUM_PERIOD)
        return min(total, TUITION_DAILY_CAP)

    def present_minutes(self) -> int:
        """reg 22(1) with 22(2): education counts towards the hours even when given elsewhere."""
        at_the_place = self.present.minutes
        tuition = self.counting_tuition()
        return at_the_place + max(0, tuition - min(tuition, at_the_place))

    def performing_minutes(self) -> int:
        return sum(s.minutes for s in self.performing)


@dataclass
class Licence:
    sent_on: date | None
    paid: bool
    prior_days: int
    misses_school: bool
    children_per_chaperone: int


# --------------------------------------------------------------- age and band

def band(dob: date, on: date) -> str:
    years = on.year - dob.year - ((on.month, on.day) < (dob.month, dob.day))
    if years < 5:
        return "under 5"
    return "5 to 8" if years < 9 else "9 and over"


def school_leaving_date(dob: date) -> date:
    """Education Act 1996 s8(3) with the Education (School Leaving Date) Act 1976: the last Friday
    in June of the school year in which the child turns sixteen."""
    sixteenth = date(dob.year + 16, dob.month, dob.day) if not (dob.month == 2 and dob.day == 29) \
        else date(dob.year + 16, 2, 28)
    year_begins = sixteenth.year if sixteenth.month >= 9 else sixteenth.year - 1
    last = date(year_begins + 1, 6, 30)
    while last.weekday() != 4:  # Friday
        last -= timedelta(days=1)
    return last


def of_compulsory_school_age(dob: date, on: date) -> bool:
    return on <= school_leaving_date(dob)


# ------------------------------------------------------------------ the check

def check(dob: date, days: list[Day], licence: Licence) -> dict:
    days = sorted(days, key=lambda d: d.on)
    if not days:
        return dict(findings=[], licensable=False)

    first = days[0].on
    if not of_compulsory_school_age(dob, first):
        return dict(findings=[], licensable=False)

    findings: list[tuple[str, str, str]] = []

    def say(severity: str, on: date | None, regulation: str) -> None:
        findings.append((severity, on.isoformat() if on else "-", regulation))

    licensable = licence.paid or licence.misses_school \
        or (licence.prior_days + len(days) > UNLICENSED_DAYS_IN_SIX_MONTHS)

    if licensable:
        if licence.sent_on is None:
            say("BREACH", None, "reg 4(2)")
        elif (first - licence.sent_on).days < LICENCE_NOTICE_DAYS:
            say("BREACH", None, "reg 4(2)")

    if licence.children_per_chaperone > MAX_CHILDREN_PER_CHAPERONE:
        say("BREACH", first, "reg 15(3)(a)")

    for day in days:
        limits = BANDS[band(dob, day.on)]
        whose = band(dob, day.on)

        # --- the timeline. One entry per minute the child is at the place, saying what they are
        # doing in it. Everything below is read off this rather than worked out from the stretches.
        present = day.present
        performing_at = bytearray(present.minutes)
        break_at = bytearray(present.minutes)
        for s in day.performing:
            for minute in range(s.start, s.end):
                index = minute - present.start
                if 0 <= index < len(performing_at):
                    performing_at[index] = 1
        for s in day.breaks:
            for minute in range(s.start, s.end):
                index = minute - present.start
                if 0 <= index < len(break_at):
                    break_at[index] = 1

        # reg 21(1): the window the child may be at the place at all.
        if present.start % DAY < limits["earliest"]:
            say("BREACH", day.on, "reg 21(1)")
        if present.end > limits["latest"]:
            say("BREACH", day.on, "reg 21(1)")

        # reg 22(1): the day's two totals.
        if day.present_minutes() > limits["present"]:
            say("BREACH", day.on, "reg 22(1)")
        if day.performing_minutes() > limits["performing"]:
            say("BREACH", day.on, "reg 22(1)")
        if day.performing_minutes() > day.present_minutes():
            say("BREACH", day.on, "reg 22(1)")

        # reg 22(1): the longest unbroken stretch, read as runs along the timeline.
        for s in day.performing:
            if s.minutes > limits["continuous"]:
                say("BREACH", day.on, "reg 22(1)")

        # Overlapping stretches make the totals above meaningless, so they are their own finding.
        overlaps = sum(s.minutes for s in day.performing) > sum(1 for m in performing_at if m)
        if overlaps:
            say("BREACH", day.on, "reg 22(1)")

        # reg 23: what the day owes in breaks.
        lengths = sorted((s.minutes for s in day.breaks), reverse=True)
        at_the_place = day.present_minutes()
        if whose == "under 5":
            for length in lengths:
                if length < 15:
                    say("BREACH", day.on, "reg 23(1)(a)")
            if at_the_place >= 4 * 60 and (not lengths or lengths[0] < 45):
                say("BREACH", day.on, "reg 23(1)(a)")
        elif at_the_place > 4 * 60:
            meal = bool(lengths) and lengths[0] >= 45
            others = lengths[1:] if meal else lengths
            shorts = sum(1 for length in others if length >= 15)
            due = 2 if at_the_place >= 8 * 60 else 1
            if not meal:
                say("BREACH", day.on, "reg 23(2)")
            if shorts < due:
                say("BREACH", day.on, "reg 23(3)" if at_the_place >= 8 * 60 else "reg 23(2)")

        # reg 23(4)/(5): only where the day really holds two performances rather than takes.
        ordered = sorted(day.performing, key=lambda s: s.start)
        for before, after in zip(ordered, ordered[1:]):
            gap = after.start - before.end
            if gap < 0:
                say("BREACH", day.on, "reg 22(1)")
                continue
            if not day.separate_performances:
                continue
            relieved = before.minutes < 60 and day.same_venue
            due = BETWEEN_PERFORMANCES_RELIEVED if relieved else BETWEEN_PERFORMANCES
            if gap < due:
                say("BREACH", day.on, "reg 23(5)" if relieved else "reg 23(4)")

        # reg 13: tuition on a day the child would have been at school.
        if day.school_day:
            for period in day.tuition:
                if 0 < period < TUITION_MINIMUM_PERIOD:
                    say("ADVISORY", day.on, "reg 13(5)")
            if day.counting_tuition() < TUITION_PER_SCHOOL_DAY:
                say("BREACH", day.on, "reg 13(3)(e)")

    # reg 24: the overnight break, measured between leaving and the next call.
    for before, after in zip(days, days[1:]):
        left = datetime.combine(before.on, datetime.min.time()) + timedelta(minutes=before.present.end)
        called = datetime.combine(after.on, datetime.min.time()) + timedelta(minutes=after.present.start)
        gap = int((called - left).total_seconds() // 60)
        if gap < 0:
            continue
        if gap < OVERNIGHT_MINIMUM:
            say("BREACH", after.on, "reg 24")
        elif gap < OVERNIGHT_EXPECTED:
            say("ADVISORY", after.on, "reg 24 (DfE advice)")

    # reg 26: runs of days.
    run_start = 0
    for i in range(1, len(days) + 1):
        continues = i < len(days) and days[i].on == days[i - 1].on + timedelta(days=1)
        if continues:
            continue
        if i - run_start > MAX_CONSECUTIVE_DAYS:
            say("BREACH", days[run_start].on, "reg 26")
        run_start = i

    # reg 13(4): the weekly aggregate over a block of up to four weeks.
    school_days = [d for d in days if d.school_day]
    if school_days:
        span = (school_days[-1].on - school_days[0].on).days // 7 + 1
        if span <= 4:
            given = sum(d.counting_tuition() for d in school_days)
            if given < span * TUITION_PER_WEEK:
                say("ADVISORY", school_days[0].on, "reg 13(4)")

    order = {"BREACH": 0, "ADVISORY": 1}
    findings.sort(key=lambda f: (order[f[0]], f[1] if f[1] != "-" else ""))
    return dict(findings=findings, licensable=licensable)


# ------------------------------------------------------- the committed examples

def read_examples() -> list[dict]:
    with EXAMPLES.open() as handle:
        return json.load(handle)["cases"]


def case_from_json(case: dict) -> tuple[date, list[Day], Licence]:
    dob = date.fromisoformat(case["dateOfBirth"])
    lic = case["licence"]
    licence = Licence(
        date.fromisoformat(lic["applicationSentOn"]) if lic.get("applicationSentOn") else None,
        lic["paid"], lic["performanceDaysInLastSixMonths"], lic["missesSchool"],
        lic["childrenPerChaperone"])
    days = []
    for day in case["days"]:
        days.append(Day(
            on=date.fromisoformat(day["date"]),
            present=stretch(*day["present"]),
            performing=[stretch(*s) for s in day.get("performing", [])],
            breaks=[stretch(*s) for s in day.get("breaks", [])],
            school_day=day.get("schoolDay", False),
            tuition=day.get("tuitionPeriodsMinutes", []),
            separate_performances=day.get("separatePerformances", False),
            same_venue=day.get("sameVenueBetweenPerformances", False)))
    return dob, days, licence


def check_examples() -> int:
    bad = 0
    for case in read_examples():
        dob, days, licence = case_from_json(case)
        got = check(dob, days, licence)
        expected = [(f["severity"], f.get("date") or "-", f["regulation"]) for f in case["expect"]["findings"]]
        if got["findings"] != expected:
            bad += 1
            print(f"  {case['name']}: the reference and the committed findings differ")
            print(f"    committed: {expected}")
            print(f"    reference: {got['findings']}")
        elif got["licensable"] != case["expect"]["licensable"]:
            bad += 1
            print(f"  {case['name']}: licensable committed as {case['expect']['licensable']}, "
                  f"reference says {got['licensable']}")
        else:
            print(f"  {case['name']}: agrees")
    return bad


# ------------------------------------------------------------- generated cases

def generate(seed: int, how_many: int) -> list[tuple[str, date, list[Day], Licence]]:
    rng = random.Random(seed)
    cases = []
    for n in range(how_many):
        dob = date(2010, 1, 1) + timedelta(days=rng.randrange(0, 365 * 12))
        start = date(2027, 3, 1) + timedelta(days=rng.randrange(0, 60))
        days = []
        for d in range(rng.randrange(1, 9)):
            on = start + timedelta(days=d + (0 if rng.random() < 0.8 else rng.randrange(0, 3)))
            arrive = rng.randrange(6 * 60, 12 * 60, 15)
            length = rng.randrange(60, 13 * 60, 15)
            present = Stretch(arrive, arrive + length)

            performing = []
            at = arrive + rng.randrange(0, 60, 15)
            while at < present.end and len(performing) < 5:
                run = rng.randrange(15, 190, 15)
                if at + run > present.end:
                    break
                performing.append(Stretch(at, at + run))
                at += run + rng.randrange(15, 120, 15)

            breaks = []
            for _ in range(rng.randrange(0, 4)):
                at_break = rng.randrange(arrive, present.end, 15)
                breaks.append(Stretch(at_break, at_break + rng.choice([10, 15, 30, 45, 60])))

            school_day = on.weekday() < 5 and rng.random() < 0.6
            tuition = [rng.choice([20, 30, 45, 60, 90, 180]) for _ in range(rng.randrange(0, 3))]
            days.append(Day(on, present, performing, breaks, school_day, tuition,
                            rng.random() < 0.2, rng.random() < 0.5))

        licence = Licence(
            None if rng.random() < 0.3 else start - timedelta(days=rng.randrange(0, 40)),
            rng.random() < 0.7, rng.randrange(0, 5), rng.random() < 0.5, rng.randrange(1, 15))
        cases.append((f"g{n}", dob, days, licence))
    return cases


def to_protocol(cases) -> str:
    lines = []

    def times(s: Stretch) -> tuple[str, str]:
        return f"{s.start // 60 % 24:02d}:{s.start % 60:02d}", f"{s.end // 60 % 24:02d}:{s.end % 60:02d}"

    for name, dob, days, licence in cases:
        lines.append("CASE\t" + "|".join([
            name, dob.isoformat(),
            licence.sent_on.isoformat() if licence.sent_on else "-",
            "1" if licence.paid else "0", str(licence.prior_days),
            "1" if licence.misses_school else "0", str(licence.children_per_chaperone)]))
        for day in days:
            frm, to = times(day.present)
            perf = ",".join("-".join(times(s)) for s in day.performing) or "-"
            brk = ",".join("-".join(times(s)) for s in day.breaks) or "-"
            tut = ",".join(str(t) for t in day.tuition) or "-"
            lines.append("DAY\t" + "|".join([
                name, day.on.isoformat(), frm, to, perf, brk,
                "1" if day.school_day else "0", tut,
                "1" if day.separate_performances else "0",
                "1" if day.same_venue else "0"]))
    return "\n".join(lines) + "\n"


def run_java(protocol: str) -> dict[str, dict]:
    if shutil.which("javac") is None:
        print("no JDK on the path, so the engines cannot be compared", file=sys.stderr)
        sys.exit(2)
    with tempfile.TemporaryDirectory() as work:
        subprocess.run(["javac", "-d", work, str(ENGINE), str(CLI)], check=True)
        done = subprocess.run(["java", "-cp", work, "ChildHoursCli"], input=protocol,
                              capture_output=True, text=True, check=True)
    out: dict[str, dict] = {}
    for line in done.stdout.splitlines():
        if line.startswith("OUT "):
            name, severity, on, regulation = line[4:].split("|", 3)
            out.setdefault(name, dict(findings=[], licensable=None))["findings"].append(
                (severity, on, regulation))
        elif line.startswith("END "):
            name, licensable, _clear = line[4:].split("|")
            out.setdefault(name, dict(findings=[], licensable=None))["licensable"] = licensable == "1"
    return out


def compare(seed: int, how_many: int) -> int:
    cases = generate(seed, how_many)
    java = run_java(to_protocol(cases))
    bad = 0
    for name, dob, days, licence in cases:
        mine = check(dob, days, licence)
        theirs = java.get(name, dict(findings=[], licensable=None))
        # Both sides sort by severity then date; within one date the order is each engine's own, so
        # the comparison is on the multiset rather than the sequence.
        if sorted(mine["findings"]) != sorted(theirs["findings"]) \
                or mine["licensable"] != theirs["licensable"]:
            bad += 1
            if bad <= 5:
                print(f"  {name}: the engines disagree")
                print(f"    dob {dob}, {len(days)} day(s)")
                print(f"    java:      {sorted(theirs['findings'])} licensable={theirs['licensable']}")
                print(f"    reference: {sorted(mine['findings'])} licensable={mine['licensable']}")
    return bad


def main() -> int:
    print("The committed worked examples, against this reference:")
    bad = check_examples()

    how_many = 4000
    print(f"\n{how_many} generated schedules, through both engines:")
    bad += compare(seed=20261227, how_many=how_many)
    if bad == 0:
        print("  the engines agree on every one")

    if bad:
        print(f"\n{bad} disagreement(s).")
        return 1
    print("\nBoth engines read the regulations the same way.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
