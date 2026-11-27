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

In order:

1. the actual mileage you recorded — reported as `ACTUAL`;
2. failing that, the mileage the platform stated in the offer — reported as
   `OFFER_STATED`, and the trip carries the warning "Actual mileage not
   recorded, so the offer's figure was used";
3. failing that, nothing — reported as `NONE`, distance costs are left out, and
   the trip carries the warning "No mileage recorded".

**Mileage variance** is actual minus offer-stated, and only exists when both
are known. It is the figure that shows how much further trips really are than
advertised.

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
net per mile    = net profit ÷ mileage            null when there is no mileage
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
