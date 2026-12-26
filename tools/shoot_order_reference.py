"""Independent reference for CineScout's shooting-order engine.

The Java finds the cheapest order by dynamic programming over sets. Nothing here does. Each
instance is answered twice, by two methods that share no code with it or with each other:

1. Brute force: every permutation, priced from the definition of waiting. No cleverness, so
   nothing to get wrong, but only feasible for small shoots.
2. OR-Tools CP-SAT, a constraint solver written by other people, given the same rules as
   constraints. It proves its optimum, and reaches sizes brute force cannot.

It also solves the rehearsal problem (CSPLib prob039), whose best answer, 17, was published in
2003, so the model is tied to a result nobody here produced.

Run: python3 tools/shoot_order_reference.py            (checks the committed fixture)
     python3 tools/shoot_order_reference.py --write    (also rewrites it)
"""

import argparse
import itertools
import json
import os
import random
import sys

from ortools.sat.python import cp_model

FIXTURE = os.path.join(os.path.dirname(__file__), "..", "docs", "shoot-order", "worked-example.json")
BRUTE_FORCE_BLOCKS = 7


def working_days(case, order):
    """Who works on each shoot day, in the given order."""
    return [set(day) for b in order for day in case["blocks"][b]["cast"]]


def cost(case, order):
    """Waiting, from the definition: paid days between first and last on which somebody does not work."""
    days = working_days(case, order)
    total = 0
    for who, rate in enumerate(case["rates"]):
        worked = [d for d, cast in enumerate(days) if who in cast]
        if not worked:
            continue
        waiting = sum(1 for d in range(worked[0], worked[-1] + 1) if who not in days[d])
        if case["payDaysOff"]:
            waiting += sum(case["daysOffAfter"][d] for d in range(worked[0], worked[-1]))
        total += waiting * rate
    return total


def starts(case, order):
    at, out = 0, {}
    for b in order:
        out[b] = at
        at += len(case["blocks"][b]["cast"])
    return out


def allowed(case, order):
    start = starts(case, order)
    for b, at in start.items():
        if at not in case["blocks"][b]["mayStart"]:
            return False
    for a, b in zip(order, order[1:]):
        if case["daysOffAfter"][start[b] - 1] == 0 and [a, b] in case["tooClose"]:
            return False
    if case["venueTogether"]:
        runs = [v for v, _ in itertools.groupby(order, key=lambda b: case["blocks"][b]["venue"])]
        named = [v for v in runs if v >= 0]
        if len(named) != len(set(named)):
            return False
    return True


def moved(case, order):
    now = starts(case, range(len(order)))
    return sum(1 for b, at in starts(case, order).items() if at != now[b])


def brute_force(case):
    """The least (cost, blocks moved) over every permutation, or None when no order is allowed."""
    n = len(case["blocks"])
    return min(((cost(case, p), moved(case, p)) for p in itertools.permutations(range(n)) if allowed(case, p)), default=None)


def cp_sat(case):
    """The same question put to a constraint solver: the least (cost, blocks moved), or None."""
    blocks, rates = case["blocks"], case["rates"]
    n, total = len(blocks), sum(len(b["cast"]) for b in blocks)
    m = cp_model.CpModel()
    at = {(b, d): m.new_bool_var(f"at{b}_{d}") for b in range(n) for d in range(total)}
    start = []
    for b, block in enumerate(blocks):
        m.add_exactly_one(at[b, d] for d in range(total))
        for d in range(total):
            if d not in block["mayStart"] or d + len(block["cast"]) > total:
                m.add(at[b, d] == 0)
        start.append(sum(d * at[b, d] for d in range(total)))
    for d in range(total):
        m.add_exactly_one(at[b, s] for b, block in enumerate(blocks) for s in range(max(0, d - len(block["cast"]) + 1), d + 1))
    for a, b in case["tooClose"]:
        length = len(blocks[a]["cast"])
        for d in range(length, total):
            if case["daysOffAfter"][d - 1] == 0:
                m.add(at[a, d - length] + at[b, d] <= 1)
    if case["venueTogether"]:
        for v in {block["venue"] for block in blocks if block["venue"] >= 0}:
            there = [b for b in range(n) if blocks[b]["venue"] == v]
            first, last = m.new_int_var(0, total, ""), m.new_int_var(0, total, "")
            for b in there:
                m.add(first <= start[b])
                m.add(last >= start[b] + len(blocks[b]["cast"]))
            m.add(last - first == sum(len(blocks[b]["cast"]) for b in there))
    bill = []
    for who, rate in enumerate(rates):
        shifts = [(b, i) for b, block in enumerate(blocks) for i, cast in enumerate(block["cast"]) if who in cast]
        if not shifts:
            continue
        first, last = m.new_int_var(0, total - 1, ""), m.new_int_var(0, total - 1, "")
        for b, i in shifts:
            m.add(first <= start[b] + i)
            m.add(last >= start[b] + i)
        bill.append(rate * (last - first + 1 - len(shifts)))
        if case["payDaysOff"]:
            for d in range(total - 1):
                if case["daysOffAfter"][d] == 0:
                    continue
                held, begun, going = (m.new_bool_var("") for _ in range(3))
                m.add(first <= d).only_enforce_if(begun)
                m.add(first > d).only_enforce_if(~begun)
                m.add(last > d).only_enforce_if(going)
                m.add(last <= d).only_enforce_if(~going)
                m.add(held >= begun + going - 1)
                bill.append(rate * case["daysOffAfter"][d] * held)
    now = starts(case, range(n))
    moves = sum(1 - at[b, now[b]] for b in range(n))
    m.minimize(sum(bill) * (n + 1) + moves)
    solver = cp_model.CpSolver()
    solver.parameters.num_workers = 4
    solver.parameters.random_seed = 1
    status = solver.solve(m)
    if status == cp_model.INFEASIBLE:
        return None
    if status != cp_model.OPTIMAL:
        raise SystemExit(f"{case['name']}: CP-SAT did not finish")
    value = round(solver.objective_value)
    return value // (n + 1), value % (n + 1)


def made_up(rng, name, blocks, cast, *, long=0.15, venues=0, off=0.2, close=0.0, barred=0.0, pay_off=False, keep_now=True):
    """A random shoot. Entirely invented: no production, performer or fee in it is real."""
    lengths = [rng.choice([2, 3]) if rng.random() < long else 1 for _ in range(blocks)]
    total = sum(lengths)
    case = {
        "name": name,
        "rates": [rng.choice([1, 3, 10, 25, 40]) * 1000 for _ in range(cast)],
        "blocks": [],
        "daysOffAfter": [rng.choice([1, 2]) if rng.random() < off else 0 for _ in range(total - 1)],
        "tooClose": [[a, b] for a in range(blocks) for b in range(blocks) if a != b and rng.random() < close],
        "venueTogether": venues > 0,
        "payDaysOff": pay_off,
    }
    at = 0
    for length in lengths:
        case["blocks"].append({
            "cast": [sorted(w for w in range(cast) if rng.random() < 0.4) for _ in range(length)],
            "venue": rng.randrange(-1, venues) if venues else -1,
            "mayStart": sorted(({at} if keep_now else set()) | {d for d in range(total) if rng.random() >= barred}),
        })
        at += length
    return case


def rehearsal():
    """CSPLib prob039, the rehearsal problem: a piece lasting n is a block of n days with the same players."""
    players = ["110101101", "110111010", "110000110", "100011001", "001011110"]
    lengths = [2, 4, 1, 3, 3, 2, 5, 7, 6]
    total = sum(lengths)
    return {
        "name": "CSPLib prob039, the rehearsal problem",
        "rates": [1] * 5,
        "blocks": [{"cast": [[p for p in range(5) if players[p][b] == "1"]] * n, "venue": -1, "mayStart": list(range(total))}
                   for b, n in enumerate(lengths)],
        "daysOffAfter": [0] * (total - 1),
        "tooClose": [],
        "venueTogether": False,
        "payDaysOff": False,
    }


def instances():
    rng = random.Random(1993)
    yield rehearsal()
    for i in range(12):
        yield made_up(rng, f"small, no rules {i}", rng.randint(2, 7), rng.randint(1, 6))
    for i in range(24):
        yield made_up(rng, f"small, every rule {i}", rng.randint(3, 7), rng.randint(2, 6), venues=rng.choice([0, 2, 3]),
                      close=0.15, barred=0.25, pay_off=rng.random() < 0.5)
    for i in range(10):
        # So many dates ruled out that often nothing is left: "no order works" has to be right too.
        yield made_up(rng, f"tight {i}", rng.randint(4, 6), 4, venues=2, close=0.25, barred=0.55, keep_now=False)
    for i in range(6):
        yield made_up(rng, f"medium {i}", rng.randint(9, 11), 6, venues=rng.choice([0, 3]), close=0.08, barred=0.1,
                      pay_off=i % 2 == 0)


def answer(case):
    solved = cp_sat(case)
    if len(case["blocks"]) <= BRUTE_FORCE_BLOCKS:
        by_hand = brute_force(case)
        if by_hand != solved:
            raise SystemExit(f"{case['name']}: brute force says {by_hand}, CP-SAT says {solved}")
    now = list(range(len(case["blocks"])))
    return {
        "costNow": cost(case, now),
        "allowedNow": allowed(case, now),
        "best": None if solved is None else {"cost": solved[0], "moved": solved[1]},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()

    cases = [{**case, "expected": answer(case)} for case in instances()]
    published = cases[0]["expected"]
    if (published["costNow"], published["best"]["cost"]) != (49, 17):
        raise SystemExit(f"the rehearsal problem's published figures are 49 and 17, not {published}")
    none = sum(1 for case in cases if case["expected"]["best"] is None)
    print(f"{len(cases)} instances agree, {none} of them with no allowed order; the rehearsal problem comes to 17 as published")

    text = json.dumps({
        "comment": "Written by tools/shoot_order_reference.py. Except for the rehearsal problem (CSPLib prob039) every "
                   "shoot is random and invented. 'cast' lists who works on each of a block's days; 'moved' is the fewest "
                   "blocks that change day among the cheapest orders.",
        "cases": cases,
    }, separators=(",", ":")).replace('{"name"', '\n{"name"') + "\n"
    if args.write:
        with open(FIXTURE, "w") as out:
            out.write(text)
    elif open(FIXTURE).read() != text:
        sys.exit("docs/shoot-order/worked-example.json is not what this script produces")


if __name__ == "__main__":
    main()
