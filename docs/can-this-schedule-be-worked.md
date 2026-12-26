# Can this schedule be worked?

The most documented safety problem in film production is the hours, and it is the one a scheduling
tool is best placed to see. **The hours are on the call sheet weeks before anybody works them.** A
schedule that cannot be worked safely is visible in pre-production and is usually noticed on the
night.

## The gap this is really for

Collective agreements set turnaround — the rest between one day's wrap and the next day's call — at
somewhere between ten and twelve hours, and surveys of the industry find it is routinely shorter in
practice.

But the clock starts at wrap and stops at call. **Travel sits inside it as though it were rest.** A
ten-and-a-half-hour turnaround with a three-hour move in it is seven and a half hours, before
anybody has eaten or washed.

CineScout knows one piece of that travel exactly: how far the unit moved between one day's venue and
the next day's. So that is the piece taken off.

### What is *not* taken off, and why that is said out loud

The journey between the base and wherever people actually sleep. CineScout does not know it and does
not guess it.

The consequence is stated on every report: **these figures are the most rest available, not the rest
taken.** Inventing a commute to make the number look complete would have been worse than leaving the
gap visible.

## The overnight move

Nothing else in CineScout works this out. The company-move report covers moves *within* a day,
between scenes on the same date. This is the move people make **overnight** — last venue of one day
to first venue of the next.

It comes out of whatever the route cache already holds. **Nothing is looked up**: a safety report
should not spend the project's routing budget, and a move with no route on record is reported as
unknown rather than estimated off a straight line. The report says how many were unknown and where
to go to have them looked up.

Three states, kept distinct:

| | |
| --- | --- |
| Same venue two days running | a known **zero** — nothing to drive |
| A route on record | the move, taken off |
| No route on record | **unknown** — that turnaround is wrap-to-call only, and says so |

"Nothing to drive" is not the same as "nobody knows how far it is", and collapsing them would make
a schedule look better than it is.

## Runs of long days

The pattern matters more than any single shift. The week that prompted the campaign to cap the
working day was four long days and then a nineteen-hour Friday — and there is a test in this PR that
reconstructs exactly that shape out of a schedule and checks the engine finds it.

A day off breaks the run, which is what a day off is for.

## The night-shoot trap

**A wrap at or before its own call is the next morning.** That is how a night shoot and the Friday
that runs into Saturday both arrive. Read naively, a nine-in-the-evening call wrapping at four is a
*minus-seventeen-hour day*.

The same trap appears again when a day holds several scenes: the day runs from the earliest call to
the latest wrap, and which wrap is later has to be judged on when it actually falls rather than on
the clock face. Four in the morning is later than eleven at night, and comparing the times alone
gets it backwards.

## The thresholds, and where each comes from

| Threshold | What it is |
| --- | --- |
| **10 hours** turnaround | the shorter end of what collective agreements provide; breaches counted against this |
| **12 hours** turnaround | the longer end, and what the "twelve on, twelve off" proposal asks for |
| **12 hours** worked | the "twelve on" half of the same proposal |
| **14 hours** worked | the cap the campaign started after an assistant cameraman's death asked for |
| **13 hours**, three days running | the run that gets flagged as a pattern |

Your own agreement may differ, and the report says so.

## What this deliberately does not do

**It does not score anybody's fatigue.**

Research relating sleep loss to impairment exists, and it would have been easy to map a schedule
onto that scale and print a number. That would be dressing a guess in somebody else's evidence: the
research measures people, and this measures a spreadsheet.

What it reports is hours, against thresholds it names the source of, plus one pattern. Every report
also says that prep before the call and wrap after it are **on top** of these hours — the industry
surveys put that at one to two hours a day — so even the honest figures here are the generous
reading.

## A correction worth recording

The first version of the engine took travel off at **both ends**, which models a commute. What
CineScout actually knows is the unit move, and a move is travelled **once**: somebody who slept near
yesterday's base covers it to get to today's, not there and back.

Doubling it overstated the trouble on exactly the days with least rest — which is the worst place to
be wrong, because it would have cried wolf precisely where the tool most needs to be believed.

## Where it is

| Part | Where |
| --- | --- |
| The arithmetic, with no Spring or database in it | `logistics/fatigue/Turnaround.java` |
| Gathering the schedule and the cached routes | `service/RestService.java` |
| `GET /api/projects/{id}/schedule/rest` | `web/ProjectController.java` |
| The panel | `components/CanThisBeWorked.tsx` |

## What it cannot do

- It reads the call sheet, not the timesheet. A day that overruns is not in here.
- It knows nothing about who is on which day. A turnaround that is fine for the unit may be brutal
  for one department that wrapped last and is called first.
- Prep and wrap time, travel to base, and meal breaks are all outside it.
- It takes the first confirmed venue for a day, so a day split across two venues is measured at one
  of them.
- It cannot see a driver's own journey, which is where the documented harm actually happens.

### Sources

Union campaign material, industry surveys and journalism, not peer-reviewed research, and treated as
motivation rather than evidence:

- A global union survey of working time in film and TV, which documents turnaround provisions of ten
  to twelve hours, averages of at least eleven hours a day plus one to two hours of prep and wrap,
  and notes that turnaround excludes travel to and from home or accommodation
- Reporting on crew deaths and on the "twelve on, twelve off" proposal, including the case the
  fourteen-hour cap campaign was named after
- Trade reporting on turnaround provisions in current collective agreements

The arithmetic rests on none of them. It rests on the call times in the project.
