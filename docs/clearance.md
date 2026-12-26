# Will the trucks fit?

CineScout works out each company move with OSRM's **car** profile and prints the drive time beside
it. For a producer in a hatchback that is the right answer. For a four-metre grip truck it is the
wrong one, and it is the exact failure behind most bridge strikes: the route came from a tool that
did not know the vehicle's height.

The app was handing out that kind of route with a confident time next to it, so it now checks its
own output.

## How a move is checked

Overpass's `around` filter takes a line as well as a point, so the route the app already worked out
becomes the query: every way carrying `maxheight`, `maxwidth` or `maxweight` within 25 metres of
the drive. One request per move, not one per junction. Long routes are thinned to 300 points first;
the corridor is wider than the error that introduces.

Both the legal limit and the physical one (`maxheight:physical`) are asked for. A sign says what is
allowed; the structure decides what fits, and on an arch bridge the two differ. Where a way has
both readable, the lower goes forward.

## The three rules

### Nothing is taken off a signed limit

Network Rail's protocol for signing bridges says the signed height already allows a minimum safety
margin for suspension bounce. Taking another margin off it here would second-guess the sign, turn
passable routes into blocked ones, and train people to ignore the warnings.

### The margin goes on the vehicle instead

The Road Vehicles (Construction and Use) Regulations 1986 require a vehicle over 3 metres to carry
a notice in the cab stating its travelling height — not less than the real height, and **not more
than 150 mm above it**. A truck given to this code as 4.00 m may therefore stand at 4.15 m.

So `DECLARED_HEIGHT_TOLERANCE = 0.15 m`, and anything within it is a close call to measure rather
than a pass. The figure is the regulation's own, not one chosen here.

### Unknown is reported, never dropped

| What OSM says | Verdict | Why |
| --- | --- | --- |
| `3.8` under a 4.00 m truck | BLOCKED | It does not fit |
| `4.10` under a 4.00 m truck | TIGHT | 10 cm, inside the 15 cm the declared height may be out by |
| `4.80` under a 4.00 m truck | CLEAR | 80 cm of room |
| `below_default` | UNKNOWN | Lower than the national limit, with no figure |
| `low bridge` | UNKNOWN | A limit is tagged and this cannot read it |
| `default` under a 2.6 m van | CLEAR | No sign, and the national limit is far above a van |
| `default` under a 4.95 m artic | UNKNOWN | See below |
| nothing found at all | UNKNOWN | See below |

A UK bridge with less than 16 feet 3 inches (4.95 m) of headroom must be signed, so "no sign" is a
promise up to 4.95 m and no further — and no promise at all outside the UK.

**Finding nothing is not a pass.** OpenStreetMap holds what somebody has surveyed. An empty answer
means nobody has, and the wording says so. A move that was not checked at all shows nothing on the
screen rather than a reassuring tick. Silence reading as a clear road is the one thing this must
never do.

## Reading the tags

The values in the wild are messy, and the parser is the part most likely to be wrong, so it is the
part most heavily tested.

| Value | Read as | |
| --- | --- | --- |
| `3`, `3.8`, `3 m`, `4.4 m` | metres | the forms the tagging guide asks for |
| `6'7"`, `12'6"`, `14'` | metres | feet and inches, inches optional |
| `3.8m`, `0,6`, `3.8 meters`, `7 ft` | metres | the guide calls these mistakes; they are in the data |
| `250 cm` | 2.50 m | |
| `7500 kg`, `16000 lbs`, `8 st` | tonnes | the documented weight units |
| `7 ton` | **unreadable** | a short ton and a long ton differ by a tenth |
| `2.3; 7'9"` | **unreadable** | two values; picking one would be a guess |

Reading `3.8m` matters: discarding a real limit on a technicality is how a truck ends up under a
bridge. Refusing `7 ton` matters for the same reason in reverse — guessing would have to guess
upward, putting a heavier truck onto a weaker bridge.

## What this is not

It is not a truck sat-nav. It does not route *around* a blockage, it tells you there is one. It
cannot see a restriction nobody has mapped, a temporary closure, or an arch bridge whose signed
height only applies over a marked width near the centre of the road. The driver still reads the
signs; this stops the unit discovering the problem at six in the morning.

## Sources

- Network Rail, *Prevention of strikes on bridges over highways* — the signed height carries the
  suspension-bounce margin.
- Network Rail / DfT, *Prevention of bridge strikes: a good practice guide* — bridges below 16'3"
  (4.95 m) are signed; the cab-notice duty.
- The Road Vehicles (Construction and Use) Regulations 1986 — the notice reads not more than
  150 mm above the travelling height.
- OpenStreetMap wiki, `Key:maxheight` — the value formats, and the meaning of `default`,
  `below_default` and `no_indications`.
