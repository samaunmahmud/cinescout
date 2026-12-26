# Will the schedule survive the weather?

A shoot loses days to weather. Everybody knows this, and almost nobody puts a number on it until
it has happened. The producer carries "a few weather days" chosen by feel, and finds out in week
three whether a few was enough.

This answers the question the feel is standing in for: **on the record, how many days does this
particular schedule lose, and is the contingency enough?**

## What it is, and what it is not

It is a **climatology**: what those weeks at those places are usually like, counted from the
weather archive. It is **not a forecast**. Nothing here knows what the weather will do.

That distinction decides when it is worth anything:

| When | Worth |
| --- | --- |
| Writing the schedule, deciding how many weather days to carry | This |
| Deciding whether to pay for a cover set on a particular day | This |
| The week before the shoot | A forecast. Not this. |

The panel says so on its own face rather than leaving a producer to work it out from the dates.

## How a day gets its number

For each shoot day, the archive is read for the **same calendar window in each of the last fifteen
years** — the day itself and three either side. One 4 October is one observation; the week around
it across fifteen years is enough to say something.

A day in that record counts as unworkable on the same thresholds the rest of the app already uses
for weather warnings: more than 5 mm of rain, or gusts over 50 km/h. Those two constants live in
`WeatherAdvisor` and are imported rather than copied, so a change to what counts as a washout
cannot drift between the warning and the risk model.

**Missing data is not a washout.** A day the archive has no reading for is dropped from both the
numerator and the denominator, because counting silence as good weather and counting it as bad are
both inventions.

The result is a rate with a **Wilson score interval** around it, and the number of distinct years it
rests on. The interval is shown, not hidden: 35% (18–57%) over twelve years and 35% (30–40%) over
fifteen are very different claims, and a producer deciding whether to spend money on a cover set
should be able to see which one they have. Where the record is shorter than five years the day is
listed under "too little record to say" and counted as average rather than given a figure.

## From days to a schedule

Each exterior day is a coin with its own bias. The chance of losing exactly *k* days across the
whole schedule is a **Poisson-binomial** distribution, computed exactly by convolution — not
approximated, and not collapsed to an average.

The average is the thing most tools report and the least useful number in the set. "You can expect
to lose 1.8 days" is not something anybody can plan against. What a producer needs is that it is
0 days 16% of the time and 4 or more 10% of the time, so the panel draws the whole distribution and
marks where the contingency runs out.

From that it reads off the two numbers a budget meeting actually argues about: the contingency that
makes the schedule safe **four times in five**, and **nineteen in twenty**.

**A covered day costs nothing.** A day with a cover set has somewhere to move to, so it carries a
washout probability for the record and contributes zero to the loss. That is why "worth a cover set"
exists as a separate list: the exposed days most likely to go, which is where the next cover set
should be found.

## Which days shoot outside

There is no tick box for this anywhere in the app. The setting arrives as free text from the scene
analysis, so `Setting` reads it, and — the part that matters — admits when it cannot.

- Inside is checked **before** outside. "INT. BEACH HOUSE" names a beach and shoots in a room, and
  that mistake runs one way far more often than the other.
- A scene marked both ways ("INT./EXT. CAR") counts as outside, because part of it is.
- The analysed field is read first and the scene title second, in order rather than merged: a title
  naming a kitchen should not overturn an analysis that said the scene shoots outside it.
- A setting nobody can read is counted as **exterior** and listed as an assumption. Of the two ways
  to be wrong, over-counting costs a producer contingency days they may not need; under-counting
  costs them the coverage they drop at the end of a wet week. But the count of assumed days is shown
  with the figures, because a number quietly inflated by guesses is not one to budget against
  either.

A day shooting several scenes takes the worst of them. It is only safe from the weather if
everything on it is, and it only counts as covered if everything exposed on it does.

## Cost

Fifteen years of archive per venue is a lot of calls to a free service. So the lookups are paced one
venue at a time, capped (`cinescout.schedule-risk.max-venues`, 12 by default), charged against the
same fair-use budget as the rest of the logistics work, and nothing is fetched until the producer
asks. Only an outage trips the circuit breaker; a date the archive will not serve is our problem,
not its.

## Checking the maths

Every figure was checked against an independent implementation rather than against itself:

| Thing | Checked against | Agreement |
| --- | --- | --- |
| Poisson-binomial | A Python convolution written from the definition | 12 d.p. |
| Wilson interval | `statsmodels.stats.proportion.proportion_confint(method='wilson')` | 12 d.p. |

Worked cases, all in `ScheduleRiskTest`:

- `[0.3, 0.5, 0.2]` → `0.28, 0.47, 0.22, 0.03`
- ten days at `0.1` → `0.3486784401` of losing none
- `3/20` → `[0.0524, 0.3604]`; `0/30` → `[0, 0.1135]`; `18/20` → `[0.6990, 0.9721]`

## Where it is

| Part | Where |
| --- | --- |
| The arithmetic, with no database or network in it | `logistics/schedulerisk/ScheduleRisk.java` |
| What counts as a washout | `logistics/schedulerisk/Washout.java` |
| Reading whether a scene shoots outside | `logistics/schedulerisk/Setting.java` |
| Gathering the schedule and the archive | `service/ScheduleRiskService.java` |
| `GET /api/projects/{id}/schedule/risk?contingencyDays=n` | `web/ProjectController.java` |
| The panel | `components/ScheduleWeather.tsx` |

## What it does not do

- It does not know about the forecast, and should not be read as one.
- It counts rain and wind. It does not count heat, cold, fog, snow or light, which stop shoots too.
- It takes the first confirmed venue for a scene. A day split across two venues is assessed at one
  of them.
- Climate is moving, and fifteen years of record is a backward-looking estimate on a distribution
  that is changing. It is a better estimate than a guess, not a reliable one.
