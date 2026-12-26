# What order should we shoot in?

Somebody who works on Monday and Friday is usually paid for the days between. Which days those are depends only on the
order the work is shot in. Change the order and the bill changes, with nothing different on screen.

This finds the order with the least waiting, on the dates the shoot already has, and says how sure it is.

## The problem is real and it has a name

Schedulers call a paid day of waiting a **hold**, and track it on the day-out-of-days report. SAG-AFTRA's guidance on
[consecutive employment](https://sagaftra.org/consecutive-employment) is that performers are paid from the first day
they are told to report, with one break allowed under conditions.

Researchers call it the **talent scheduling problem**. Cheng, Diamond and Lin described it in 1993 and
[proved it strongly NP-hard](https://research.polyu.edu.hk/en/publications/optimal-scheduling-in-film-production-to-minimize-talent-hold-cos/):
no method is known that stays quick as the shoot grows. Twenty days can be shot in 2.4 billion billion orders.

## What it moves

**Whole days, among the dates already on the schedule.** Which scenes fit in one day is a judgement about pages,
set-ups and light that the app does not have the facts for, so what shares a day keeps sharing it. A scene that runs
over several days ties those days together, in order, with no day off in the middle.

The rules it never breaks:

| Rule | Where it comes from |
|---|---|
| Nobody works outside the dates they can | The cast's terms, entered on the panel |
| No day goes to a date its venue is unavailable | The venue's availability |
| A day whose venue is held or booked stays put | The venue's availability. A pencil is a question, so it fixes nothing |
| Ten hours between a wrap and the next day's call | The same floor as [Can this schedule be worked?](can-this-schedule-be-worked.md) |
| A day you tick stays put | The panel |
| A venue is finished before the unit goes elsewhere | On by default. The panel says what this rule adds to the waiting |

Among orders that cost the same it takes the one that moves the fewest days. Nobody should be asked to rebook a day for
nothing.

## How it finds the answer

**Up to 20 movable days, exactly.** Who is waiting on a day depends on *which* work came before it, never on the order
that work was done in. So of all the ways to have shot the same set of days, only the cheapest needs remembering. That
is dynamic programming over sets: about a million sets for 20 days. A 20-day shoot took about half a second here.

Two rules need a little more than the set. Rest depends on what was shot *last*, so the state also remembers which kind
of day that was, where days that rule out the same followers count as one kind. The venue rule needs nothing extra: a
venue is unfinished when some of its days are in the set and some are not.

**Past 20, up to 60, it searches.** It reorders eleven neighbours at a time exactly, lifts single days out and puts them
back elsewhere, and starts again from a shaken-up order twelve times. The shaking is seeded, so one schedule always gets
one answer.

A search cannot know it found the best. So it also works out a **floor** that no order can beat:

1. Split the days into groups small enough to solve exactly.
2. Solve each group as if the others did not exist and there were no rules.
3. Add the answers up.

This is a true floor for two reasons. If somebody waits on a day when only their own group is scheduled, they also wait
on it when more work is put in between. And no day is in two groups, so nothing is counted twice.

The panel says "the best there is" only when the order was proven. Otherwise it says the most that could still be saved.
**The floor is loose.** On random shoots of 16 to 19 days it came to a bit over half of the true best, so a wide gap
says little about the order and a lot about the floor.

## How it was checked

Nothing here marks its own homework.

| Claim | Checked against |
|---|---|
| The exact answer is the cheapest | [`tools/shoot_order_reference.py`](../tools/shoot_order_reference.py): every permutation for small shoots, and OR-Tools CP-SAT, a constraint solver written by other people, for all of them |
| "No order works" is right | The same, on shoots with most dates ruled out |
| The fewest days move | The same |
| The model is the published one | The rehearsal problem, [CSPLib prob039](https://cgi.cse.unsw.edu.au/~tw/csplib/prob/prob039/spec.html), whose best answer is 17. In script order it is 49. Both come out |
| The floor is a floor | 1,500 random shoots with every rule, looking for one whose best order is cheaper than its floor. None was |
| The search is any good | 60 random shoots of 16 to 19 days that can also be solved exactly. It found the best in 59 and was 0.2% over in the other |
| The browser draws the same waiting | Its day codes, priced, match the reference's figures |

Java and TypeScript read one fixture, [`worked-example.json`](shoot-order/worked-example.json), which only Python writes.
CI solves it all again on every pull request. Apart from the rehearsal problem, every shoot in it is random and invented.

The restarts exist because of that sixth row. The first version searched once and found the best in 37 of the 60, missing by up to
30%.

## What it does not know

- **What a hold really costs.** Every waiting day is counted at the full day rate. An agreement may pay less, or let
  the production release somebody and bring them back later. Neither is modelled.
- **What a rate it has not been given would be.** Until everybody who works more than one day has a rate, it counts days
  instead of money and names who is missing. It does not guess.
- **Whether two days at two venues are really one move.** A day at two places counts as the first of them.
- **Weather, light, permits, travel, set building or performance.** An actor may need to play the ending last. Tick that
  day to keep it.
- **Hours that are not on the schedule.** A day with no call or no wrap cannot be checked for rest. The panel counts
  them.

Overnight travel is not taken off the ten hours here, as it is in *Can this schedule be worked?*. Look there after
taking an order.

## Taking the order

"Use this order" moves every scene at once or none. Each move names the dates it expects the scene to have, and the lot
is refused if anybody changed one since. "Put it back" sends the same moves the other way round.
Every change is in the activity log.

## Where it is

| Part | File |
|---|---|
| The solver, with no Spring or database in it | `logistics/shootorder/ShootOrder.java` |
| From a schedule to a question and back | `logistics/shootorder/ShootPlan.java` |
| Gathering, wording, and moving the scenes | `service/ShootOrderService.java` |
| `GET /api/projects/{id}/schedule/order`, `POST .../schedule/dates`, `PUT .../cast-terms` | `web/ShootOrderController.java` |
| The cast's rates and dates | `V34__cast_terms.sql` |
| The panel | `components/ShootOrderPanel.tsx`, `lib/shootOrder.ts` |
