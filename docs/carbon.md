# What a company move costs the air

A production's carbon report usually has a hole in it exactly where the locations department lives. Travel is the single largest line on most shoots and the one no tool fills in, so it quietly defaults to zero while the generators, the hotel nights and the catering are all counted to two decimal places.

CineScout already works out the road distance between the day's venues, which is the one number the calculation needs. So it fills the hole.

## Where the numbers come from

Every factor is a published row from the **UK Government greenhouse gas conversion factors (DESNZ/DEFRA), 2026 set**, released on 11 June 2026, in kilograms of CO₂ equivalent per *vehicle* kilometre. They are quoted, not averaged or adjusted, so any figure the app produces can be traced back to the row it came from.

| Vehicle | kg CO₂e per km | Row |
| --- | ---: | --- |
| Car, fuel unknown | 0.16591 | Business travel — land → Cars (by size) → Average car → Unknown fuel |
| Car, petrol | 0.16152 | …→ Average car → Petrol |
| Car, diesel | 0.17265 | …→ Average car → Diesel |
| Car, hybrid | 0.12961 | …→ Average car → Plug-in hybrid |
| Car, battery electric | 0.02951 | …→ Average car → Battery electric. Includes the power stations' emissions and the losses getting it down the wire |
| Van, up to 3.5 tonnes, fuel unknown | 0.25612 | Delivery vehicles → Vans → Average (up to 3.5 t) |

**Fuel unknown is the default**, because it is what a production hiring cars actually knows. Fuel-unknown is also the row the government intends for exactly that case.

The 2026 figures moved very little from 2025 — the average car fell 0.8% (0.16725 → 0.16591) and the average van rose 0.7% (0.2543 → 0.25612) — so a schedule costed last season does not change much when the new set lands. The grid electricity factor fell 26%, which is why the electric comparison is worth re-running each year.

## What is assumed, and what is not

The only number here that is **not** published is the convoy: four cars and two vans, a small unit on a one-day shoot. It is a guess, and the app says which convoy it used every time it shows a figure, so nobody mistakes it for a measurement of their unit. Set your own and the figure follows it.

## What this deliberately does not do

**It does not model trucks.** The published HGV factors are per *tonne*-kilometre and depend on how laden the vehicle is: a rigid over 17 tonnes emits about 18% more CO₂ per kilometre fully laden than at half load, and 18% less when empty. CineScout knows neither the weight nor the load, so a truck figure here would be invention dressed as arithmetic. A production moving a lighting truck should take the distance from here and the factor from the freight tables.

**It does not count the crew getting to work.** Unit moves are what CineScout can see. Crew travel from home is usually larger still, and it belongs in a carbon tool that knows the call list.

**It is not a certified footprint.** It is the travel line, worked out from published factors and stated distances, to put in one. Productions reporting through albert or any other scheme should feed these kilometres and factors into that, not quote this instead of it.

## Sources

- Department for Energy Security and Net Zero and Defra, *UK Government GHG Conversion Factors for Company Reporting 2026*, published 11 June 2026 — the factor set itself.
- *2026 Government greenhouse gas conversion factors for company reporting: Methodology paper* — Table 22 for vans, and the laden-state effect on HGVs quoted above.
- The published 2025 set, for the year-on-year comparison.
