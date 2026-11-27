# How every figure is worked out

This is the reference for the arithmetic. If a number in the app surprises you,
the answer is in here.

Three rules run through all of it:

1. **Nothing is stored as a decimal fraction.** Money is a whole number of
   cents, distance a whole number of thousandths of a mile, rates a whole
   number of micro-cents. Floating point is not used anywhere in the
   calculations, so two identical exports can never disagree.
2. **Rounding happens once, at a named place, in a named direction.** Never
   twice, and never implicitly.
3. **A figure that cannot be worked out is reported as unknown.** It is never
   quietly turned into a zero, because a zero looks like a fact.

---

## 1. The units

| Thing | Stored as | Resolution | Why that resolution |
| --- | --- | --- | --- |
| Money | whole cents, in a 64-bit integer | $0.01 | Cents are what you are paid in. Range is about ±$92,233,720,368,547,758. |
| Distance | thousandths of a mile | 0.001 mi | Finer than any odometer or delivery app reports, both of which show tenths at best. |
| Fuel quantity | thousandths of a gallon or litre | 0.001 gal | Pumps report hundredths. |
| A rate per mile, per hour or per gallon | micro-cents per unit | $0.00000001 | Pump prices carry tenths of a cent ($3.459). So do mileage and depreciation rates. Storing these as cents would round real money away on every trip. |
| Fuel economy | thousandths of a mile per gallon | 0.001 mpg | A measured 30.527 mpg keeps its meaningful digits. |
| A moment in time | milliseconds since 1970, UTC | 1 ms | Absolute, so it cannot shift when a phone changes time zone. |

Arithmetic uses the checked `Math.addExact` family, so an overflow throws an
error rather than silently wrapping round to a negative number.

## 2. Rounding

**Direction: half up.** `0.005` becomes `0.01`. This is what a person doing the
sum on paper does, and it is what a receipt does.

**Once only.** An amount is rounded a single time, from its full precision
straight to cents. `12.3449999` becomes `12.34`, not `12.35`: rounding to three
places first and then to two would be double rounding, which is a real and
well-known way to drift. There is a test named for this.

**Where it happens.** Exactly one place in a cost calculation: the moment a
rate times a quantity becomes money. Everything after that is integer addition,
which is exact.

## 3. Splitting an amount without losing a cent

When one amount has to be divided into parts — a monthly insurance bill shared
across a month of trips — the **largest-remainder method** is used:

1. Work out each part's exact share as a fraction.
2. Give each part the whole number of cents below its share.
3. Hand the leftover cents out one at a time, to the parts with the largest
   fractional remainder first. Ties go to the earlier part, so the result is
   the same every time.

The parts therefore **always add up to exactly the original amount**. Dividing
and rounding each part independently would lose or create cents; over a year of
trips that drifts. There is a test that splits many amounts across many part
counts and checks the total every time.

When every weight is zero, the amount is split as evenly as possible instead,
with the earliest parts taking the leftover cents.

## 4. Which records count

| Status | Earnings, mileage and costs | Counted in the acceptance rate |
| --- | --- | --- |
| `OFFERED` — recorded, not yet acted on | no | **no** — undecided, so it is left out of both sides of the rate |
| `DECLINED` | no | yes, as a decline |
| `ACCEPTED` — taken, still being driven | no | yes, as an acceptance |
| `COMPLETED` | **yes** | yes, as an acceptance |
| `CANCELLED` | **yes** | yes, as an acceptance |

`CANCELLED` counts towards earnings on purpose: a cancelled order is often
part-paid, and the miles driven to the pickup were really driven.

Records you have deleted are left out of every figure. Deleting a trip gives
its share of any standing charge back to the remaining trips rather than losing
it.

## 5. The mileage used for costs

A delivery is not one drive, it is up to four, and a platform pays for exactly
one of them.

| Leg | Where it is recorded | Paid? |
| --- | --- | --- |
| **To the pickup** — from wherever you were to the store | on the trip | no |
| **The delivery** — pickup to customer | on the trip | yes, roughly |
| **Away again** — to the next store, or back to a waiting zone | on the trip | no |
| **Home at the end** — from wherever the night finished | on the **shift** | no, and optional |

Every one of them burns fuel and wears the car, so **all four are costed
identically**. An offer's stated mileage refers only to the second.

The arithmetic:

```
earning miles  = delivery miles recorded, else the offer's claim
unpaid miles   = to the pickup + away again
billable miles = to the pickup + earning miles + away again
```

`billable miles` is what fuel and every per-mile cost are worked out from, and
what should match an odometer. The drive home is added at shift level
(section 8a), not to any trip.

**Which figure the delivery leg came from** is reported on every trip:

1. the delivery mileage you recorded — `ACTUAL`;
2. failing that, the mileage the platform stated — `OFFER_STATED`, with the
   warning "Actual mileage not recorded, so the offer's figure was used";
3. failing that, nothing — `NONE`, and the warning "No mileage recorded".

A trip with only an unpaid leg recorded still has billable miles, because that
driving really happened.

**A trip you did not do has no billable miles at all.** A declined or
undecided offer keeps whatever mileage it claimed — that is what makes an
acceptance rate meaningful — but no car ever moved for it, so it reports no
miles driven and costs nothing. Reporting "all miles driven" against a trip
you turned down would be a plain untruth, and the exported spreadsheet leaves
that cell blank.

**Mileage variance** is `delivery miles − offer-stated miles`, and only exists
when both are known. The unpaid legs are deliberately excluded: the offer never
claimed to cover them, so counting them here would overstate how badly the
platform understated the distance.

**Unpaid share of miles** is `unpaid miles ÷ all miles driven`. It is `null`,
not zero, until some unpaid mileage has been recorded — a 0% would read as "none
of my driving was unpaid", which is a claim rather than an absence of data.

### Counting each mile once

The legs are separate fields, so the same mile can be entered twice if you are
not careful. The rule is in the app, under "What's this?" on the driving
section: **if the drive away doubles as the drive to your next pickup, put it on
one trip or the other, not both.**

## 6. Fuel cost per trip

This is the one calculation with real method behind it, so it is spelled out in
full. Every trip records which of the four routes below produced its figure,
and that is exported in the "Fuel basis" column.

### 6a. Measuring economy between two fill-ups

The **tank-to-tank method**. For two consecutive fill-ups of the same vehicle:

```
distance  = odometer at the later fill-up − odometer at the earlier one
volume    = the fuel bought at the LATER fill-up
economy   = distance ÷ volume
```

The fuel that fills the tank back up is exactly the fuel that was burned
getting there — *provided both stops filled the tank right up*. So an interval
is only used when **both** fill-ups are marked as full tanks. That is what the
"Filled the tank right up" switch is for.

An interval is also rejected, and the reason recorded, when:

- the later odometer reading is **lower** than the earlier one (readings out of
  order, or one mistyped — an odometer never runs backwards, and this is never
  treated as a negative distance);
- the odometer did not move at all;
- either fill-up was a part fill.

The first fill-up of a vehicle has no distance behind it, so it sets the
starting odometer and a known price, and nothing else.

### 6b. Fuel cost per mile

```
fuel cost per mile = pump price per gallon ÷ miles per gallon
fuel cost of a trip = fuel cost per mile × the mileage from section 5
```

### 6c. Which economy figure is used, in order

1. **`MEASURED_INTERVAL`** — the trip's time falls inside a measured interval.
   Its measured economy and the price paid at the end of it are used. Most
   reliable.
2. **`ROLLING_AVERAGE`** — the vehicle's overall measured economy, priced at
   the most recent pump price at or before the trip.
3. **`STATED_EFFICIENCY`** — the economy you entered for the vehicle, at that
   same price. The trip shows "using the figure you entered".
4. **`UNAVAILABLE`** — not enough information. Fuel cost is **left out**, and
   the trip carries the warning "Not enough fuel receipts yet to work out a
   fuel cost". Nothing is invented.

A trip dated before your first receipt uses the earliest known price, which is
far closer to the truth than nothing.

### 6d. The rolling average is not an average of the mpg figures

```
rolling economy = (total measured miles) ÷ (total measured gallons)
```

It is **not** the mean of the per-tank mpg figures. Averaging mpg values
over-weights short tanks and produces a number the vehicle never achieved. With
400 miles on 10 gallons and then 20 miles on 1 gallon, the mean of 40 and 20 is
30 mpg; the real figure is 420 ÷ 11 = 38.18 mpg. There is a test named for
this.

## 7. Other operating costs

Four kinds, each with dates so that history stays true. When your insurance
goes up in March you end the old rule in February and start a new one, and
January's profit does not silently change.

| Kind | Charged | Needs |
| --- | --- | --- |
| `PER_MILE` | rate × the mileage from section 5 | a rate per mile |
| `PER_HOUR` | rate × the trip's own duration | a rate per hour, and both a start and a finish time. Without times, the cost is left out and the trip warns "No start and finish time, so hourly costs are not included". |
| `PER_TRIP` | a flat amount, once | an amount |
| `FIXED_PER_PERIOD` | see section 8 | an amount, a period and an allocation basis |

A rule applies to a trip when it is active, its dates cover the trip's date,
and it is either for that vehicle or for all vehicles.

## 8a. The drive home

A shift can record one more thing: the miles home at the end.

It is **optional, and blank is a real answer.** Whether the run home is
business mileage at all is a judgement the driver has to make, and the app
refuses to make it for them:

- some treat it as ordinary commuting and would never charge it against the
  night's earnings;
- some do not go straight home — groceries, picking someone up — and then the
  drive is partly or wholly nothing to do with the work.

So nothing is assumed and nothing is estimated. **Entering a figure is the
decision to count it; leaving it empty leaves it out completely.** A driver who
detoured can enter just the direct-route part. Null is stored as null, never as
zero, so "none" and "not counted" stay distinguishable all the way into the
export, where the cell is blank rather than `0.000`.

What it is charged:

| Cost | Applied? | Why |
| --- | --- | --- |
| Fuel | **yes** | the fuel was burned |
| Per-mile rules | **yes** | the wear happened |
| Per-trip rules | no | no trip was being done |
| Per-hour rules | no | the clock had stopped |
| Standing charges | no | already shared across the trips |

It is costed at the fuel rate and the rules in force on the day the shift
**ended**, which is when the driving happened.

**It belongs to the shift, never to a trip.** That is deliberate: a trip's own
profit has to stay a property of that trip, because it is the number used to
judge the next offer, and it must not move because of something that happened
after the last delivery. The identity is therefore:

```
period net profit = sum of each trip's net profit − cost of the drives home
```

A period with shifts but no trips still has figures, and a period with trips
but no shifts still has figures.

## 8. Standing charges, and why a per-trip share moves

A standing charge — insurance, a phone plan — is a bill for a whole period. It
is shared across the **earning trips in that period**, weighted by your choice
of:

- **miles driven** (the default: most standing costs of running a car track
  distance more closely than time or order count),
- **time taken**, or
- **number of trips** (an even split).

The shares are worked out with the largest-remainder method from section 3, so
they **always add up to exactly the charge**.

**The whole period's amount is shared out even when the period is not over.**
November's insurance costs what it costs whether or not the month has finished.
The consequence is that a trip's share **settles downwards as more trips are
recorded**: the first trip of the month briefly carries the whole bill.

That is why every screen and the export report **two** net figures:

| Figure | Meaning |
| --- | --- |
| **Net before standing charges** | Gross earnings less this trip's own costs. Depends only on the trip. **Never changes.** This is the one to judge an offer by. |
| **Net profit** | The above, less this trip's share of standing charges. The honest whole-period figure. Moves as the period fills up. |

The per-trip screens lead with the first, because a driver deciding whether to
take the next offer needs a number that does not move under them.

## 9. The trip figures

```
gross earnings  = base pay + tips + incentives     (missing parts count as zero)
direct costs    = fuel + per-mile + per-hour + per-trip costs
                  charged on ALL the trip's miles, unpaid legs included
total overhead  = direct costs + share of standing charges
net before standing = gross earnings − direct costs
net profit      = gross earnings − total overhead
pay versus offer = gross earnings − offered pay
```

A trip you declined earns nothing and costs nothing, whatever is in its fields.

Derived rates, each `null` rather than a wrong number when it cannot be worked
out:

```
net margin      = net profit ÷ gross earnings     null when nothing was earned
net per mile    = net profit ÷ ALL miles driven   null when there is no mileage
net per hour    = net profit ÷ duration           null when there is no duration
```

## 10. Totals

Every total is a plain sum of the exact per-trip values. Nothing is averaged
and then re-averaged, which is how rounding drift gets into a report. Ratios
are worked out once, at the end, from the exact totals — so the daily figures
always add up to the monthly one, exactly.

```
acceptance rate = accepted offers ÷ offers you decided on
```

Offers recorded but not yet acted on are excluded from both sides.

### Hours, and which hours

| Basis | Used when | What it measures |
| --- | --- | --- |
| `CLOCKED` | shifts are recorded | logged-on time, **waiting included** |
| `ON_TRIP` | no shifts recorded | only the time spent on trips |
| `NONE` | no usable times | nothing — the hourly figures show a dash |

Clocked time is the honest one, and it produces a lower hourly figure than
counting only trip time. Every screen says which basis it used.

## 11. Days, weeks, months

Buckets are worked out in **your time zone**, never UTC. A trip finished at
00:30 on Saturday belongs to Friday night's takings in Denver and to Saturday's
in Berlin, and only the time zone can decide that. Weeks **start on Monday**,
following ISO-8601, which is also how most delivery platforms draw their pay
weeks.

A trip is counted at the moment it finished, if known; otherwise the latest
moment it is known to have existed. One rule, used everywhere, so a trip is in
the same day, week and shift on every screen and in the export.

## 12. Determinism

Given the same records, the same cost rules and the same time zone, every
figure is identical, in the same order, on any machine. Nothing in the
calculations reads a clock, a locale or a random number. That is what makes an
export reproducible — two exports of the same records are byte-for-byte
identical, which CI checks on every push — and what makes the test suite worth
anything.
