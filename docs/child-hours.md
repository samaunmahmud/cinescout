# Children on set: the hours the law allows

A child on a call sheet is not a scheduling detail. The hours are set in law, the licence comes
from the child's home local authority, and the authority may refuse it outright if the application
arrives fewer than twenty-one days before the first day. That deadline is the part productions lose
days to: by the time a schedule is firm enough to apply against, the three weeks have often gone.

The limits are tighter than most people expect. An ordinary ten-hour crew day is illegal for a
nine-year-old twice over — it is half an hour past the time they may even be *present* for, before
anybody has filmed anything.

CineScout already holds call times, wrap times and which parts are in which scene, so it can say
weeks ahead which days break which regulation instead of leaving it to be found when the licence is
refused.

## Scope, and what this is not

**England only.** Wales, Scotland and Northern Ireland license child performances under their own
instruments, with different numbers. Guessing at them would be worse than saying nothing, so the
engine is told a date of birth and a plan and the caller is responsible for only asking about
England.

**This is not a licence and it is not legal advice.** It reports what the regulations say about a
plan. Every finding names the regulation it comes from so a production co-ordinator can check it
rather than take it on trust.

**Findings are split in two.** A `BREACH` is the regulations as made. An `ADVISORY` is guidance —
the Department for Education's departmental advice, or what licensing authorities commonly impose
as a condition. The longer overnight rest below is the main one. Guidance is reported as guidance
and never dressed up as law.

## The numbers

From reg 22(1) Table 2, with the times from reg 21(1) Table 1. The bands change on the child's
birthday, and the engine reads the band again for each day, so a child who turns nine mid-schedule
gets the longer hours from that morning.

| | under 5 | 5 to 8 | 9 to school leaving age |
|---|---|---|---|
| At the place, per day | 5h | 8h | 9h 30m |
| Performing or rehearsing, per day | 2h | 3h | 5h |
| In one go, without a break | 30m | 2h 30m | 2h 30m |
| Not there before | 07:00 | 07:00 | 07:00 |
| Not there after | 22:00 | 23:00 | 23:00 |

Education required under reg 13 counts towards the hours at the place **even when it is given
somewhere else** (reg 22(2)). Three hours of tutoring at the hotel still comes off the day.

**Breaks** (reg 23). Under fives: every break at least 15 minutes, and at least one of 45 minutes
for a meal once they are there four hours or more. Five and over, more than four hours and under
eight: one meal break of 45 minutes and one other of at least 15. Eight hours or more: those, plus
one further break of 15 minutes. A single long break is the meal break and is not also counted as
one of the short ones.

**Overnight** (reg 24): at least 12 hours between leaving the place one day and arriving the next.
The DfE's advice expects no less than 14, and an authority may make that a condition — so anything
between 12 and 14 hours is reported as an advisory rather than passed in silence.

**Days in a row** (reg 26): not more than six. A gap starts the count again.

**Between two performances on the same day** (reg 23(4)): an hour and a half, which may be cut to
45 minutes where the earlier one ran under an hour and needs no travel (reg 23(5)).

This last one is the rule most easily got wrong in a film tool. It is about two *performances* — a
matinee and an evening show — not about the gaps between takes. Reading it as a rule about takes
would report a breach every time a child waited half an hour between setups, which is most of a
shoot day. So a day has to say which it is, and on a film unit it is almost always takes:
`Day.onSet(...)` is the constructor that says so.

**Chaperones** (reg 15(3)(a)): at most twelve children to one chaperone.

**Tuition** (reg 13): three hours on a day the child would otherwise have been at school, in
periods of half an hour or more — reg 13(5) disregards anything shorter, so six twenty-minute
pieces are two hours on paper and nothing at all in law. Reg 13(4) allows a block of up to four
weeks to be aggregated at six hours a week instead, which the engine reports against as an
advisory.

## Whether a licence is needed at all

Section 37(3)(a) of the Children and Young Persons Act 1963: a performance needs no licence where
nobody is paid more than out-of-pocket expenses, no school is missed, and the child has performed
on no more than three days in the preceding six months. The fourth day needs one. Days already
behind the child and days in the plan both count towards the four.

Where a licence *is* needed, reg 4(2) gives the authority grounds to refuse it if the application
arrives under 21 days before the first day. The engine reports the date the application has to be
in by, because that is the part worth knowing in advance.

## School leaving age

These regulations stop applying when the child stops being of compulsory school age, and that is
not their sixteenth birthday. Under s8(3) of the Education Act 1996 with the Education (School
Leaving Date) Act 1976 there is one leaving date a year — the last Friday in June — and a child
leaves on that date in the school year in which they turn sixteen. A child born on 1 September 2011
leaves in June 2028; one born a day earlier, on 31 August 2011, leaves a whole school year sooner,
in June 2027. A child who turns sixteen in July leaves a fortnight before their birthday.

Past that date the engine reports nothing, rather than reporting breaches against somebody the
regulations no longer cover.

## How it is checked

The rules are in
[`ChildHours.java`](../backend/src/main/java/com/cinescout/logistics/minors/ChildHours.java). It is
pure — no Spring, no database, no network — and it has no dependencies at all, which is what lets
plain `javac` build it.

There is no library to check a rules engine against, so the regulations are read twice.
[`tools/child_hours_reference.py`](../tools/child_hours_reference.py) decides the same questions
again, written from the regulations rather than from the Java, and built the other way round: the
Java walks each day rule by rule, the reference lays out a timeline a minute at a time and reads
the facts off it. An off-by-one in one is unlikely to be the same off-by-one in the other.

CI runs them against each other over 4,000 generated schedules from a fixed seed — 56,351 findings
on that seed, exercising all fourteen of the regulations above — and both against the cases
committed in
[`docs/child-hours/worked-example.json`](child-hours/worked-example.json), which are also the
examples the Java test suite asserts. If the two engines ever part company, or either drifts from
the committed examples, the `Child hours` job and the backend tests go red together.

To run it locally, from the repository root:

```
python3 tools/child_hours_reference.py
```

It needs a JDK and nothing else.

**Honest limits of that check.** Both readings are mine, so they share any misreading of the
regulations themselves — agreement proves the arithmetic, not the interpretation. The numbers were
taken from the instrument as made and cross-read against the NNCEE's September 2024 practitioner
guide, which agrees on the table above, the 21-day notice, the twelve-children ratio and the
four-day rule. I was not able to confirm against the *revised* text on legislation.gov.uk whether
regs 21 to 28 have been amended since 2014; the NNCEE guide lists no amendments to them, but that
is weaker evidence than the revised text would be and is worth checking before anybody relies on
this.

## What is not here yet

The engine is the part that can be got right in isolation and checked. It is not yet wired to the
schedule, because CineScout does not hold what it needs: a child's date of birth, and their
performing stretches and breaks for each day. `cast_terms` holds the speaking parts, their day rate
and their availability window, and is the natural place for the date of birth to go; the per-day
plan needs somewhere new. That data model and the screen for entering it are the next step, and
doing it by inventing break times from call and wrap would have produced confident findings about a
day nobody had actually planned.

## Sources

- [The Children (Performances and Activities) (England) Regulations 2014, SI 2014/3309](https://www.legislation.gov.uk/uksi/2014/3309/body/made) — regs 4, 13, 15, 21–26, as made.
- Children and Young Persons Act 1963, s37(3)(a) — the unlicensed four-day rule.
- [Child performance and activities licensing legislation in England: departmental advice](https://assets.publishing.service.gov.uk/media/5a80d475e5274a2e87dbc0e2/Child_performance_and_activities_licensing_legislation_in_England_-_departmental_advice_-_final.pdf), Department for Education — the fourteen-hour overnight expectation.
- [A Guide to Child Performance Licensing in England](https://www.nncee.org.uk/downloads/4223/nncee-a-guide-to-child-performance-licensing-september-2024-updated), NNCEE, September 2024 — the practitioner guide used as the cross-read.
- Education Act 1996, s8(3), with the Education (School Leaving Date) Act 1976 — the leaving date.
