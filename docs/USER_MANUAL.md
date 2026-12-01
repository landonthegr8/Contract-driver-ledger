# Using Contract Driver Ledger

## The short version

1. **Record offers as they come in.** Platform, pay, claimed miles, and what
   you decided. Ten seconds. The pay and mileage can be filled in later.
2. **Add every fill-up**, with the pump price, the quantity and the odometer.
   Tick "filled the tank right up" when you did.
3. **Set your running costs once**, under Setup.
4. **Look at Today** to see what you actually kept.
5. **Export a spreadsheet** now and then. That is your only backup.

If you would rather be walked through it in order, the app has the same thing
built in: the **?** at the top of the Today screen opens twelve numbered steps,
from setting up your car to reading the figures. It is also the first card in
Setup. Everything below is the long version of that.

---

## What the app is for

A delivery offer says "$7.25, 4.2 miles". By the time you have finished it, you
have driven 5.8 miles, waited eleven minutes, burned sixty cents of fuel and
put wear on a car that costs you something every mile. The $7.25 was never the
number that mattered.

Contract Driver Ledger records the offer, records what actually happened, and does that
arithmetic. The figure it leads with is **what you kept**.

It also records the offers you turn down, which is how you find out whether a
platform's offers are getting worse and whether declining more is working.

## The four tabs

### Today

The glance screen. Pick a period — today, this week, this month, all time — and
see:

- **Kept after costs** — the big number. What was left after fuel and running
  costs.
- **Where it went** — offered pay, what was actually paid, split into base, tips
  and bonuses, then every cost taken off it, down to the same figure.
- **What that works out to** — an hour, a mile, trips, offers taken, miles
  driven, and how much further the trips were than the offers claimed.
- **Right now** — start or end a shift, record an offer, add fuel.

A period with no records shows zeroes under its own name. It never shows
another period's takings.

### Records

Every offer and trip, newest first, each with its own figures. Filters: all,
finished, declined, and **needs filling in** — the trips the app could not fully
work out, usually because the pay or the mileage has not been entered yet.

Tap any record to edit or delete it.

### Fuel

Every receipt, and what each one taught the app about your car. At the top: your
measured miles per gallon and how many stretches of driving it has been able to
measure. Each receipt shows the miles since the last full tank, the economy
measured across it, and the fuel cost per mile that came out.

### Setup

How to use this (the numbered walk-through), the platforms you work, your
vehicles, the mileage check, running costs, your data (export, import, delete
everything), and a plain note about why there is no automatic sync.

---

## Recording an offer

**Platform**, **when the offer came in**, and **pay offered** are what matter at
the time. Everything else can wait.

**What happened**: Finished, Declined, Cancelled, or Not decided. Choose
Declined and the app stops asking about pay — a declined offer earns nothing and
costs nothing, but it still counts towards your acceptance rate.

**What it really paid** appears only for trips you took:

- **Base pay received** — what the platform paid, before tips.
- **Tip** — often different from what the offer suggested.
- **Bonus or promotion** — peak pay, challenges, and the rest.
- **When you finished** — gives the app your real hourly rate.

**Minutes the offer claimed** is the second thing an offer tells you, after
the money, and it is worth writing down because it is often badly wrong in one
direction.

A batch of twenty-five parcels billed as an hour and three quarters that takes
you three hours is not a rounding error. Whatever it paid, your real rate is
58% of the one the offer implied. The app keeps the claim, shows how far over
it ran, and puts two figures side by side in your spreadsheet: **the hourly rate
the offer implied** — its own pay divided by its own estimate, a number no
platform ever shows you — and **the hourly rate it really paid.**

Nothing is costed from the claim and no total rests on it. It is the platform's
word, kept so it can be checked, exactly like the mileage it quotes.

**If you shopped for it** appears for trips you took, and is for the orders
where you go in and shop the list yourself — the ones DoorDash and Spark send
down the same queue as an ordinary delivery, paying one figure for both halves
of the work.

- **When you walked into the store** — leave blank for an ordinary delivery.
- **When you left the store** — leave this blank and the shopping is counted to
  the end of the trip.
- **Items on the list** — how many things you had to find.

Fill the first one in and the time in the store counts as working time. That is
the whole point of it. A shop order measured only from the moment you walked out
of the store looks like a fourteen-minute job, and a $24 order over fourteen
minutes reads as a hundred dollars an hour. It was not; it was three quarters of
an hour, and the app will say so.

The item count is what tells a forty-item order for twenty dollars apart from a
four-item order for twenty dollars. Nothing else you record would.

Time in the store shows up as you type, along with the seconds per item.

**The driving** is its own section, with three boxes:

- **Miles driving to the pickup** — from wherever you were to the store.
- **Miles from pickup to the customer** — the leg the offer's mileage is about.
- **Miles driving away afterwards** — to the next store, or back to your zone.

A platform pays for the middle one. All three cost you the same fuel and the
same wear, and all three are costed identically here. The app adds them up as
you type so you can see the real total.

**The offer's mileage is treated the same way** — as a claim, not a fact. Your
figure wins; theirs is only used when you have not recorded one, and when that
happens the trip is flagged and the spreadsheet's **Mileage source** column says
`OFFER_STATED` rather than `ACTUAL`, so you can always tell which of your trips
are resting on their number. The gap shows on the Today screen as **Further than
the offers claimed**.

**Count each mile once.** If the drive away doubles as the drive to your next
pickup, put it on one trip or the other, not both.

### Letting the phone measure a drive

Under the mileage boxes is **Record this drive**. Pick which drive it is — to
the pickup, to the customer, or away afterwards — start it when you pull away,
and stop it when you arrive. The app suggests whichever box is still empty,
which is usually the drive you are about to do, and you can change it.

The first time you use it, Android will ask for permission to read your location
and to show a notification. Both are needed:

- **Location**, because that is what measures the distance.
- **Notifications**, because a notice stays on screen the whole time a recording
  is running. The app will not record without one. Reading your location with
  nothing on screen to say so is not something this app is willing to do, so if
  you refuse notifications it refuses to record, and tells you why.

While it runs, the notification shows the miles so far. You can leave the app,
open Maps, drive, and come back to a running measurement — it keeps going.

**It reads the speed your phone's GPS reports, rather than working out how far
apart its positions were.** That distinction matters more than it sounds.
Comparing positions counts the way a stationary phone's reported position
wanders as if it were driving, and the errors pile up instead of cancelling —
an earlier version of this app read **40% over** on a real 25-mile drive for
exactly that reason. Speed comes from Doppler shift in the satellite signal and
is not affected by it, and a parked car reports no speed at all.

**Check it against your own odometer anyway.** Setup → Check the mileage
measuring. That is how the 40% was found, and it is the only thing that can
tell you the current version is right.

When you stop, the app shows what it measured, how many positions it used, how
many it threw away, and how long it took. If too few came through — a parking
garage, a bad window of sky — it says the measurement is not worth trusting and
tells you to check it against your dashboard. Keep it or throw it away; keeping
it puts the number in the box, where you can still change it.

The app remembers that a figure was measured rather than typed, and says so in
your spreadsheet. If you record a drive twice, the second one replaces the
first: one drive, one number.

**Nowhere you have been is saved.** There is no place in the app's records to
put a location, and there never will be. It keeps the distance, not the route.
Nothing is sent anywhere — the app has no permission to use the internet at
all.

**Leave anything you do not know.** A blank field stays unknown; it does not
become a zero. Trips with gaps show up under "Needs filling in" so you can
come back to them.

The form opens with the platform and the vehicle you used last time. It never
pre-fills pay or mileage, because a wrong number that looks right is worse than
an empty box.

### When a job falls apart

Two buttons, under **If the job falls apart** on the trip, and the difference
between them is not only the money.

- **Terminate — no pay.** Something anomalous happened and the job is simply
  over. You usually get to keep whatever small thing you have, so there is no
  drive back to anywhere, and there is no pay.
- **Terminate with return — base pay only.** The items have to go back to the
  store. The base pay stands, the tip does not, and **it costs you the drive
  back**, which nobody pays for.

The app asks about those return miles straight away, because when you press the
button you have not driven them yet — they are the easiest miles in the whole
job to forget, and they are entirely unpaid. The record-a-drive button points
at the drive back rather than at a delivery that is not going to happen.

Either way **the trip stays in your records.** You drove the miles and you
spent the time, whatever came of it, and a job that vanished from the ledger
would make your evening look better than it was. Both pay fields stay editable
afterwards: the app fills in what normally happens, and you can see your own
statement, which it cannot.

Your spreadsheet gets a **How it ended** column, so you can count how often it
happens and on which platform.

## Adding fuel

**Price on the pump**, **how much went in**, and **odometer now** are all
required, because without all three the receipt teaches the app nothing.

Enter the pump price exactly as shown, tenths of a cent included: `3.459`, not
`3.46`. Those tenths are kept.

**Filled the tank right up** matters more than it looks. Fuel economy can only
be measured between two *full* tanks — the fuel that fills the tank back up is
the fuel that was burned getting there. Turn the switch off for a part fill and
the app will leave that stretch out of its measurement instead of producing a
wrong figure.

**Receipt total** is optional. Leave it blank and the app works it out from
price times quantity. Enter it and the app uses your number, because pumps
round their own way and a reconciled total should match the paper.

**Paid with** is a label you choose: "Visa ...4821", "Fuel card", "Cash". The
app refuses anything that looks like a full card number. It does not store card
details and has no way to use one.

### When will it know my real fuel economy?

After **two full fill-ups**. The first sets a starting odometer; the second
closes off a measured stretch. Until then, every trip says it is using the
figure you entered rather than one it measured.

## Shifts

Tap **Start shift** when you log on, **End shift** when you log off.

When you end a shift the app asks one question: **how many miles home?**

That one is genuinely your call, so there are two buttons and neither is a
cancel. Leave it blank and tap **Don't count it** if you think of the run home
as ordinary commuting, or if you are not going straight back — stopping for
groceries makes that driving nothing to do with the job. Enter the miles and
tap **End shift** to have them costed like any other mile. If you did detour,
enter just the direct-route part.

Whatever you enter is charged for fuel and per-mile wear. It is not charged
per-trip or per-hour, and it takes no share of a standing charge, because no
trip was being done and the clock had stopped. It is counted against the shift,
so it never changes what any individual trip was worth.

This changes the hourly figure, and it is the honest version. Without a shift,
the app can only count time spent on trips, which ignores every minute spent
waiting for an offer. With one, your hourly rate is earnings over time you were
actually working — a lower number, and the true one. Every screen says which
basis it used.

## Checking the mileage measuring

**Setup → Check the mileage measuring.** Drive somewhere you can read a real
figure off the car, with this running, then put that figure in.

This is the only way to find out whether the miles the app measures mean
anything. Everything else about the measuring is tested — the arithmetic
against independently worked-out distances, the filtering against made-up
position data — and none of it says whether it reads like a real road.

Nothing here touches your records. A check belongs to no trip and no shift and
never appears in any mileage total.

Three things worth knowing before you read the result:

- **Use a long drive.** The same hundred feet of error is a fifth of half a
  mile and nothing at all of twenty miles. A short hop will tell you the app is
  terrible when it isn't. Ten miles or more is worth something.
- **Reading short is expected.** A curved road measured as a series of straight
  lines comes out short, and positions that look like noise are thrown away
  rather than counted, which comes out shorter still. A few per cent under is
  the design working.
- **Reading long is the problem.** It means movement is being counted that did
  not happen, which would pad your mileage deduction with distance you never
  drove. That's the direction that gets a person in trouble rather than merely
  out of pocket, and it's why this screen exists.

When there are several checks the app totals both sides rather than averaging
the percentages, so one short hop can't drag the overall figure around. Same
reasoning as the fuel economy.

## Your vehicles

**Setup → Your vehicles.** Add a car, rename one, correct its expected fuel
economy, or mark one as no longer in use.

Each vehicle keeps its own fuel economy, worked out from your own fill-ups, so
changing car does not quietly leave the app costing your miles at the old car's
rate. The screen shows both figures side by side: **Measured from your fill-ups**
is the one every fuel cost actually uses once it exists, and **Miles per gallon
you expect** is only used until then. Two fill-ups on the same car are what it
takes to measure one.

The factory figure is a good thing to put in "Miles per gallon you expect" if
you know it — but **use the city number**, not the combined or the highway one.
Delivery work is city driving, and the highway figure would flatter your costs
from the first day.

**Size of the fuel tank** is optional and changes no cost at all. What a mile
costs you is the price of a gallon divided by your miles per gallon, and the
size of your tank is in neither of those. It is there to catch a typo, and it is
worth filling in for that alone — see below.

One vehicle is always the one chosen by default on a new trip or fill-up. With
one car it is that car, and you never have to say so.

**There is no delete, only "not in use".** A trip or a fuel receipt naming a
vehicle that had been removed would have nothing to show you — in the app or in
your spreadsheet. Turning a vehicle off takes it off new records and keeps every
one you already made.

**No plate, no VIN, no insurance number.** None of it is needed to work out what
a mile costs you, so the app never asks and has nowhere to put it.

### The one mistake that gives you a wrong answer instead of no answer

Everywhere else, a gap shows as a dash. A mis-typed fill-up quantity does not.

Type 1.88 gallons when you put in 18.8 and the app works out ten times your real
miles per gallon, divides the fuel cost of every trip after it by ten, and shows
you the result as fact. Nothing on the screen looks odd. It is the worst thing
this app can do to you, so there are now two checks against it:

- **If the quantity is bigger than your tank**, the fuel form says so the moment
  you type it. It does not stop you saving — a pump rounds, a real tank differs
  from the book figure, and you might have filled a can too — but it will not let
  it past in silence. This check needs the tank size, which is the whole reason
  that field exists.
- **If a pair of fill-ups works out to an economy no car gets**, the app does not
  count it, and says why on that receipt. The bounds are deliberately wide: 8
  miles a gallon in a loaded truck is real and is left alone, and so is 58 in a
  hybrid. It is looking for an error of a factor of ten, which is what a decimal
  point in the wrong place does.

Either way, **the receipt is kept** — you still spent that money. It is only the
economy figure that is set aside, and the Fuel screen tells you which fill-ups
did not count and why.

### Why a fill-up shows no miles per gallon

This used to be a mystery; now each receipt says so itself. The reasons are:
it is the first fill-up for that vehicle, so there is no distance behind it yet;
one of the two stops was not a full tank; the odometer reading is lower than the
one before it; the odometer did not move; the quantity is bigger than the tank;
or the pair works out to an impossible economy. Your spreadsheet carries the
same explanation in a **Why no mileage** column.

## Driving that is on no trip

**The run out to where the work is. Moving between zones. Cruising while you
wait.** Every one of those miles costs you fuel and wear, and none of them is
on any trip.

When you end a shift the app asks for two figures, and they are different in
kind:

- **Miles driving home** — a judgement only you can make. Leave it blank if you
  think of the run home as ordinary commuting, or if you did not go straight
  home.
- **Miles no trip covered** — not a judgement. You drove them because of the
  work, during time you marked as working. Fill it in if you kept track.

Both are costed the same way: fuel and your per-mile running costs, and nothing
else. A per-trip charge makes no sense when no trip was being done, a per-hour
charge would be billing you twice for time the shift already counts, and a
standing charge is already shared out across your trips.

They show up as their own lines, in the app and in the spreadsheet, and they
come off the period's profit rather than being smeared across the trips. **A
trip's own profit stays a property of that trip** — it is the number you use to
judge the next offer, and it should never move because of something that
happened between deliveries.

Before this existed, the only place for those miles was inside the first trip's
mileage to the pickup, which made that one trip look worse than it was and every
other trip look better.

## Running costs

Fuel is measured from your receipts and is not here. These are the costs that
do not announce themselves:

| Kind | Examples |
| --- | --- |
| For every mile | tyres, servicing, the value the car loses |
| For every hour | phone and data |
| For every trip | bags, a hot pouch, a parking habit |
| Standing charge | insurance, a monthly bill you owe whether you drive or not |

The app starts with placeholders labelled "edit me", and the insurance one is
set to zero. **Change them to your own numbers.** A figure invented by an app
is not evidence.

**Changing a cost changes your past figures too.** A cost is applied when a
total is worked out, not when you enter it, so editing the amount or deleting
the cost moves every figure it ever touched, including weeks you have already
exported. Setting the amount to zero does the same thing. There is no way in
this version to change a cost from a date onwards and leave earlier months
alone, so **export first if you want a record of the numbers as they stand**.

Deleting a cost is permanent: there is no undo and no copy is kept. The
confirmation spells out exactly what will happen before you agree to it.

### Why does a standing charge share keep changing?

Insurance for November costs what it costs whether the month is over or not, so
the app shares the whole month's bill across that month's trips. Early in the
month there are few trips to share it between, so each one carries a big share;
as the month fills up each share settles down.

That is why the app shows two figures. **Net before standing charges** depends
only on that trip and never moves — judge an offer by that one. **Net profit**
includes the share, and is the honest whole-period number.

## Exporting

**Setup → Your data → Export.** Choose where to save. You get one spreadsheet
with ten sheets: every trip, every receipt, shift totals, daily, weekly and
monthly totals, which platform pays best, your cost rules, your vehicles, and a
sheet explaining in plain words how every figure was worked out.

It opens in Excel, Google Sheets, LibreOffice and Numbers. Money is real
numbers, dates are real dates, percentages are real percentages — sort it,
filter it, build your own formulas on it.

The Trips sheet carries both what you recorded and what the app worked out from
it, side by side, so you or an accountant can redo the arithmetic without
trusting ours. That includes the shopping — **Walked into store at**, **Minutes
in store**, **Items**, **Seconds per item**, **Pay per item** — and
**Mileage measured by phone**, which names the legs the phone measured and is
blank for the ones you typed. Blank there is not a complaint: a figure read off
your dashboard is often the better one. What matters is that afterwards you can
tell which is which.

**This is your backup.** There is no cloud copy: your earnings are not sent to
anyone's servers, not even your own Google account. Export somewhere that is
itself backed up, regularly.

## Importing

If a platform lets you download your own trips as a CSV, **Setup → Your data →
Import** will read it.

Choose the file, and the app shows you the column headings it found. Point each
one at the right field. Then press **See what it reads** — you get a count of
rows read, rows understood, rows skipped, and the reason for each skip, with
line numbers. **Nothing is saved until you press Save.**

A row the app cannot read is skipped and reported, never guessed at. The rest
still import.

### Reading your own export back in

Your export is an .xlsx with ten sheets, and the importer reads CSV — so to
bring records back, save the **Trips** sheet as a CSV first (any spreadsheet app
will) and point the importer at that. The column headings match on purpose, so
there is nothing to work out: **Walked into store at** and **Items** map to the
fields of the same names.

**Be clear-eyed about what this is.** It brings back trips. It does **not**
bring back fuel receipts, shifts, running costs or vehicles — the importer reads
trips only. So your export is a complete *record* you can read and keep forever,
but it is not a one-press restore, and you should not treat it as one. If that
matters to you, say so and it can be built.

## Correcting and deleting

Tap a record, change it, save. Totals update immediately.

Delete from the record's own screen. You get a confirmation that says what will
happen, and afterwards an **Undo** on the message at the bottom of the screen.
A deleted trip comes straight out of every total, and its share of any standing
charge goes back to the remaining trips rather than being lost.

**Setup → Your data → Delete every record** wipes all trips, fuel purchases and
shifts for good. Your platforms, vehicles and cost settings are kept. Export
first.

**An operating cost is the one thing that is deleted permanently**, with no
undo, because a cost is not a record of something that happened — it is a
setting used to work out every total. Deleting one re-does all of those totals,
so the confirmation explains the whole consequence before you agree. See
"Running costs" above.

**Platforms: Setup → Platforms you work.** Add one this app has never heard of,
correct a name that came in wrong, or turn one off.

There is no delete, on purpose. **Turning a platform off** takes it out of the
list when you record a trip and keeps every trip you already recorded for it.
Deleting the row would leave those trips pointing at nothing, and the app and
your export would show an internal id instead of a name. Turning off does
everything deleting would, without costing you history.

**Renaming is safe.** A trip remembers which platform it was by an internal id,
never by the name, so every trip you have already recorded follows the new
spelling and no total moves. Two platforms cannot share a name.

Each platform shows what it has actually been worth to you: trips completed and
net profit.

## When the app says it does not know

Deliberate, and worth reading rather than dismissing:

| Message | What to do |
| --- | --- |
| "No mileage recorded, so distance costs are not included." | Add the mileage; this is the biggest single cost. |
| "Actual mileage not recorded, so the offer's figure was used." | Offers usually understate the distance, so your costs are being under-counted. |
| "Not enough fuel receipts yet to work out a fuel cost." | Add fill-ups with odometer readings. Two full tanks and it can measure. |
| "Pay has not been entered for this trip yet." | The trip is counted as earning nothing. |
| "No start and finish time, so hourly costs are not included." | Add the times for a real hourly figure. |
| A dash instead of a number | The app cannot work that figure out — usually dividing by no miles or no hours. A dash rather than a zero, because zero would look like a fact. |

## Why there is no automatic sync

No delivery platform offers drivers a documented, authorised way for an app to
read their trips. Apps that claim to sync are reading your screen through an
accessibility service, holding your platform password, or inferring from
notifications. All three are fragile, break whenever the platform changes its
app, and put your account at risk.

Contract Driver Ledger does none of it. It has no internet permission at all, so it
cannot contact a platform even by accident. Typing an offer takes a few
seconds, and importing a file you downloaded yourself does the rest.

If a platform ever publishes a real driver API, that is the day this changes.

## Where your data lives

In one database file in the app's private storage on your phone. No account, no
sign-in, no server. Cloud backup is deliberately off, so your earnings are not
copied to a Google account. Device-to-device transfer is on, so setting up a
new phone from your old one brings them across.

Uninstalling the app deletes everything. Export first.
