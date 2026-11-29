# Architecture

## The one decision that matters

**Every calculation lives in a module with no Android dependencies.**

```
core/   plain Kotlin/JVM. Money, mileage, fuel economy, profit, totals,
        the spreadsheet writer, the CSV reader. Kotlin stdlib and java.base
        only — no third-party runtime dependencies at all.

app/    the Android application. Compose screens, Room storage, the file
        picker. Holds no arithmetic.
```

Three things follow from it, and each is worth the split on its own:

1. **The figures can be tested anywhere.** `./gradlew :core:test` runs 201
   tests on any machine with a JDK — no Android SDK, no emulator, no phone.
   The arithmetic that decides whether a driver made money is the part most
   worth testing and the part least in need of a phone.
2. **The spreadsheet and the screen cannot disagree.** Both read the same
   finished `Ledger`. There is one calculation, performed once; the export just
   formats it a second time.
3. **A screen cannot quietly invent a number.** No composable adds, divides or
   rounds anything. If a figure is on screen, it came from `core`.

`settings.gradle.kts` goes further: the `:app` module is only included in the
build when an Android SDK is actually present. So `:core:test` cannot fail
because of a missing SDK, and a missing SDK can never be mistaken for a broken
calculation.

## The layers

```
      ┌──────────────────────────────────────────┐
      │  Compose screens        app/ui/screens   │  no arithmetic
      ├──────────────────────────────────────────┤
      │  Format, Strings, Components  app/ui     │  the only rounding, for display
      ├──────────────────────────────────────────┤
      │  LedgerRepository       app/data         │  Flow<LoadOutcome>, write outcomes
      ├──────────────────────────────────────────┤
      │  Room: entities, DAOs, mappers           │  primitives only
      ╞══════════════════════════════════════════╡
      │  Ledger  ·  Aggregator  ·  Summary       │  core/calc
      │  ProfitCalculator  ·  FuelModel          │
      ├──────────────────────────────────────────┤
      │  Trip · FuelPurchase · Shift · CostRule  │  core/model
      ├──────────────────────────────────────────┤
      │  Money · Miles · Gallons · rates         │  core/money — exact, integer
      └──────────────────────────────────────────┘
```

Dependencies point downwards only. `core` knows nothing about `app`.

### `core/money` — exact arithmetic

Inline value classes over `Long`. `Money` is cents; `Miles` is thousandths of a
mile; rates are micro-cents per unit. No floating point anywhere. Being value
classes, they compile to bare `long` fields, so the safety costs nothing at
runtime — important on a cheap phone.

Rounding happens in one place, with an explicit mode, and is documented in
[CALCULATIONS.md](CALCULATIONS.md).

### `core/model` — records that cannot be invalid

Plain data classes that validate in their constructors. A `Trip` with negative
pay cannot be constructed; a `CostRule` carrying the wrong kind of amount for
its basis cannot be constructed. So anything downstream can trust what it is
handed, and the validation messages are written for a driver to read, because
they are shown to one.

### `core/calc` — the arithmetic

`ProfitCalculator` is a pure function: the same trips, rules, fuel models and
time zone always produce identical results in the same order. Nothing reads a
clock, a locale or a random number.

It works on a **whole set of trips at once** rather than one at a time, because
a standing charge has to be shared across the trips in its period and that
cannot be decided by looking at one trip alone.

`Ledger` is the façade. `Ledger.build(...)` takes plain lists and returns every
figure every screen and the export needs.

### `core/export` — a spreadsheet writer with no library

`.xlsx` is a ZIP of XML parts, which `java.util.zip` and a string builder can
produce exactly. The alternative is a spreadsheet library of several megabytes
in an app that has to install on a cheap, nearly-full phone.

Strings are written inline rather than through a shared-strings table: slightly
larger files, a much simpler writer, and no possibility of index-mismatch
corruption.

The writer never swallows a failure. A broken stream — full disk, removed card,
cancelled save — travels straight out as an `IOException`, so the app can say
the export did not happen instead of leaving a half-written file that looks
like a backup.

Output is **byte-reproducible** (ZIP entry timestamps are fixed), so a checksum
means something and CI can detect an unintended change in the numbers.

### `app/data` — storage

Room, one database, in the app's private storage. Entities store **primitives
only** — a count of cents, a count of thousandths, a count of milliseconds, an
enum's name — because that is what SQLite stores losslessly and what will still
be readable years from now.

Explicit mappers convert between stored rows and model objects. Reading is
defensive: a row that cannot be turned into a valid record raises a
`StorageFailure` naming the record's id, so one damaged row names itself
instead of blanking the dashboard.

`LedgerRepository` exposes reads as `Flow<LoadOutcome>` and writes as
`WriteOutcome`. A read failure is **never** presented as an empty ledger: an
empty dashboard and "you earned nothing" look identical to a worried driver,
and only one of them is worth getting out of the car for.

### `app/ui` — Compose

Material 3, a single activity, a single navigation graph — so Back behaves the
same everywhere, including the Android back gesture, and predictive back is
enabled.

## Decisions worth explaining

### No ViewModels

State comes from `remember` plus `collectAsState` on the repository's flows,
and form state from `rememberSaveable`. The repository already exposes
finished, calculated state as a `Flow`; a ViewModel in between would be a
pass-through.

The activity declares `configChanges` for rotation, so it is not recreated, and
`rememberSaveable` covers process death for half-finished forms.

This is the "no more complex than the requirements justify" rule applied
honestly. A screen that needed to own real async work would get a ViewModel.

### No dependency-injection framework

Two long-lived objects — a database and a repository — held by the
`Application`. A framework to hand out two objects would be more machinery than
the problem has.

### No ORM magic in the calculations

The calculations never see a Room entity. That is what lets them be pure and
testable, and it means changing a column is a change to a mapper rather than a
change to the arithmetic.

### Wording in Kotlin, not `strings.xml`

All user-facing text is in `app/ui/Strings.kt`; only `app_name` is a resource,
because the manifest needs it as one.

For a single-language app this is a deliberate trade: Compose reads the
constants directly, the compiler catches a typo in a name, and the entire voice
of the app can be read end to end in one file. Adding a second language means
moving that file into `strings.xml`, which is mechanical. Recording it here
makes it a decision rather than an oversight.

### Soft delete everywhere

Deleting sets a `deleted_at` stamp instead of removing the row. That is what
makes Undo exact — the same record, the same id, the same place in every total —
and what lets an export explain a gap. A second, separate confirmation purges
for good.

### No destructive database fallback

`fallbackToDestructiveMigration` is deliberately not used. If a migration is
ever missing, the app fails loudly on a developer's machine rather than erasing
a driver's year of records on a phone. The rules for changing the schema are at
the top of `DriverLedgerDatabase.kt`. The build writes the generated schema
JSON to `app/schemas`, which should be committed from the first Android build
onwards so that a database change shows up in a diff. That folder is empty
today because the Android build has not yet been run.

## Accessibility

Decisions are centralised in `app/ui/Components.kt` rather than repeated:

- Section titles are marked as headings, so a screen reader can jump between
  them instead of reading everything.
- Every icon-only control has a spoken label.
- **Nothing is distinguished by colour alone.** A loss carries a minus sign and
  often a word; a warning carries an icon and text. The profit and loss
  colours are a convenience, never the only signal.
- Text comes from the Material type scale in `sp`, so the phone's font-size
  setting is honoured and nothing is pinned in pixels.
- Touch targets are at least 48dp.
- Pickers are dialogs rather than anchored dropdown menus: full-width targets,
  easier one-handed, and they read correctly to a screen reader.
- The chip rows scroll sideways rather than wrapping or clipping on a narrow
  phone.
- A figure that cannot be worked out is a dash with an explanation, not a zero.

## Testing

| Where | What | Runs without an Android SDK |
| --- | --- | --- |
| `core/src/test` | 252 tests: arithmetic, rounding, allocation, fuel method and its plausibility checks, aggregation, CSV, the spreadsheet writer, GPS distance, shop-and-deliver, failure paths | **yes** |
| `core/.../AppFacingApiTest.kt` | calls every `core` API the app module uses, with the same argument types | **yes** |
| `app/src/test` | mapper round trips, damaged rows, the permission policy, and writes against a real database: undo for trips and shifts, undo refused after a purge, the import's service naming, platform and vehicle rules, measured drives, and every schema migration the app has ever shipped | no — needs the Android SDK, and runs in CI on every push |
| `app/src/androidTest` | Room persistence, undo, export to real storage, Compose UI | no — needs a device |

`AppFacingApiTest` exists because the Android module cannot be compiled in
every environment the `core` module can — it needs the Android SDK, served from
a host some networks do not allow. The test makes the boundary between the two
modules a compile-checked contract, so a signature change in `core` fails on
any machine instead of waiting to fail in an Android build that cannot be run
there. The Android module itself *is* built and unit-tested now, on every push,
in GitHub Actions; what still has no coverage anywhere is `app/src/androidTest`,
which needs a device.
