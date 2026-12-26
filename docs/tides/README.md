# Tides

A tidal location is only a location for part of the day. A chase across wet sand needs the sea to
have gone out; a boat alongside a slipway needs it to have come in. The Port of London Authority
defines the Thames foreshore as "the part of the river exposed at low tide", which says the same
thing from the other end: on a tidal location, the ground the crew stands on exists only between
certain hours, and those hours move by about fifty minutes a day.

CineScout already works out the light and the weather on a shoot day. This is the water.

## What is here

| | |
|---|---|
| `backend/.../logistics/tides/TideAstronomy.java` | Where the sun and moon are, how fast each constituent turns, and the 18.61-year nodal wobble |
| `backend/.../logistics/tides/TideAnalysis.java` | Harmonic constants from a record of past water levels, by least squares |
| `backend/.../logistics/tides/TidePredictor.java` | Water level at a time, and the high and low waters around it |
| `backend/.../logistics/tides/TideWindows.java` | The hours the water is where the shot needs it, crossed with the light |
| `tools/tide_reference.py` | The independent reference, written before the Java |
| `worked-example.json` | The fixture all three implementations are held to |

## How a tide is predicted

A tide is the sum of a fixed set of cosine waves. Each wave's *speed* is fixed by astronomy and is
the same everywhere on earth; its *amplitude* and *phase* are fixed by the shape of the coast and
have to be measured. So prediction splits in two, and so does this code:

- **Analysis** (`TideAnalysis`) takes a record of past water levels and works out the amplitude and
  phase of each constituent. Because the speeds are already known, the problem is linear and a
  least-squares fit has one exact answer.
- **Synthesis** (`TidePredictor`) adds the waves back up at any time you like, correcting each for
  where the moon's node has got to.

Each constituent's speed comes from its six Doodson numbers. Those speeds were checked against the
constituent table shipped with [UTide](https://github.com/wesleybowman/UTide), which nobody here
wrote, and agree to better than 2e-10 cycles per hour.

## How long a record you need, and why a longer one is not always better

Two constituents can only be told apart once the record is long enough for them to drift a whole
cycle out of step. This is the Rayleigh criterion, and it is the thing most easily got wrong.

The closest pairs in this set are S2 against K2 and K1 against P1, both 0.082 degrees an hour apart.
That needs **182.6 days**. The Environment Agency's tide gauge API keeps about four weeks, so a
month of gauge data cannot honestly give you K2 or P1 at all. `TideAnalysis.fit` refuses the request
rather than returning a confident-looking answer that has split one signal in two.

Measured on the fixture, fitting a record and predicting the fortnight after it:

| Record | Constituents it can carry | Error over the next 14 days |
|---|---|---|
| 29 days | 8 | 15.5 cm rms, 30.6 cm worst |
| 60 days | 8 | 23.4 cm rms, 42.0 cm worst |
| 200 days | 10 | exact |

A sixty-day record is **worse** than a twenty-nine-day one. Nothing is wrong: at sixty days the
S2/K2 beat is near its half cycle, so the energy K2 should be carrying is being pushed into S2 at
close to the worst possible phase. "Use a longer record" is not advice that works on its own.

## Inference, and what it costs

The usual fix for a short record is to stop fitting the constituent you cannot separate and assume
it instead, tied to the one you can. `TideAnalysis.EQUILIBRIUM_INFERENCES` ties K2 to S2 and P1 to
K1 at the ratios the equilibrium tide gives them. On the fixture this takes a month of data from
15.5 cm rms to 0.8 cm.

That number flatters itself: the fixture's K2 is 0.280 of its S2, close to the 0.272 the inference
assumes. A real coast shifts both the ratio and the phase, so the gain was measured across a range:

| Real K2/S2 | Real lag behind S2 | Without inference | With inference |
|---|---|---|---|
| 0.272 | 0 deg | 15.1 cm | 0.0 cm |
| 0.272 | 40 deg | 15.1 cm | 7.6 cm |
| 0.272 | 90 deg | 15.1 cm | 15.8 cm |
| 0.150 | 60 deg | 8.5 cm | 9.7 cm |
| 0.400 | 90 deg | 22.0 cm | 19.9 cm |

Inference pays while the assumed phase is within roughly 40 degrees of the truth, breaks even near
60, and **costs accuracy past that** where the real K2 is small. It is offered rather than applied
by default, and `inferenceHelpsWhileItsPhaseAssumptionIsCloseAndHurtsOnceItIsNot` pins both ends of
that so nobody later mistakes it for a free win.

## The constants here are not a real port

No openly licensed set of UK harmonic constants was available when this was written. The UK
Hydrographic Office licenses its Admiralty constants, and the Environment Agency's
[tide gauge API](https://environment.data.gov.uk/flood-monitoring/doc/tidegauge) is open data under
the Open Government Licence but publishes **observed** levels only, for about the last four weeks,
at 44 stations — which is a quarter of the record the Rayleigh criterion asks for.

So `worked-example.json` holds **synthetic** constants. They prove the arithmetic and the astronomy.
They are not any coastline, and no number in this directory should be used to plan a real shoot.

Wiring a real source to `TideAnalysis` is the next piece of work and is deliberately not in this
change: the engine can be checked without it, and a parser written against a response nobody here
has seen could not be.

## Running the checks

```sh
pip install "utide==0.4.0"
python3 tools/tide_reference.py          # checks against UTide, writes nothing
python3 tools/tide_reference.py --write  # also rewrites worked-example.json
```

CI runs both, and fails if regenerating the fixture changes it.
