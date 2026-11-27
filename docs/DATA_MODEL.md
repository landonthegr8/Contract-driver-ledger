# Data model

One SQLite database, `driverledger.db`, in the app's private storage. Six
tables. No foreign-key constraints between them on purpose: a trip keeps
working when the vehicle it points at is retired, and a figure is never lost to
a cascade.

## Rules for every table

- **Values are primitives.** Money is a count of cents; distance a count of
  thousandths of a mile; a rate a count of micro-cents; a moment a count of
  milliseconds since 1970 UTC; an enum its own name as text. What SQLite can
  store losslessly, and what will still be readable without this app.
- **Ids are random UUIDs**, generated on the device, so a restored backup and a
  live database can never hand out the same id for two different records.
  Nothing about a driver is encoded in them.
- **Deletion is a stamp, not a removal.** `deleted_at` being non-null means
  deleted: out of every figure, still there for Undo.
- **Anything added after version 1 must be nullable or carry a default**, so a
  row written by an older version of the app stays valid.

## `trips`

One row per offer, from the moment it appears to whatever became of it.

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | UUID |
| `service_id` | TEXT | which platform |
| `status` | TEXT | `OFFERED`, `DECLINED`, `ACCEPTED`, `COMPLETED`, `CANCELLED` |
| `offered_at` | INTEGER | epoch ms. The only required timestamp |
| `offered_pay_cents` | INTEGER | pay as advertised |
| `offered_milli_miles` | INTEGER, null | distance as advertised |
| `accepted_at` | INTEGER, null | epoch ms |
| `started_at` | INTEGER, null | epoch ms |
| `completed_at` | INTEGER, null | epoch ms |
| `base_pay_cents` | INTEGER, null | actually received, before tips |
| `tips_cents` | INTEGER, null | |
| `incentives_cents` | INTEGER, null | |
| `pickup_milli_miles` | INTEGER, null | the unpaid drive **to** the store |
| `actual_milli_miles` | INTEGER, null | the delivery itself, pickup to customer |
| `return_milli_miles` | INTEGER, null | the unpaid drive **away** afterwards |
| `vehicle_id` | TEXT, null | |
| `shift_id` | TEXT, null | |
| `notes` | TEXT, null | up to 2,000 characters |
| `deleted_at` | INTEGER, null | |
| `created_at`, `updated_at` | INTEGER | epoch ms |

Indexed on `offered_at`, `completed_at`, `service_id`, `shift_id`, `deleted_at`.

Every money and distance column is nullable except the offered pay, because a
driver recording an offer at a red light can save the platform, the pay and the
time and fill in the rest later. Null means unknown and is never treated as
zero.

## `fuel_purchases`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | UUID |
| `vehicle_id` | TEXT | |
| `purchased_at` | INTEGER | epoch ms |
| `price_micro_cents_per_unit` | INTEGER | micro-cents a gallon. A $3.459 pump price is 345,900,000 |
| `volume_milli_units` | INTEGER | thousandths of a gallon or litre |
| `odometer_milli_miles` | INTEGER | thousandths of a mile. What makes economy measurable |
| `recorded_total_cents` | INTEGER, null | the receipt total when entered; otherwise price × quantity |
| `payment_method_label` | TEXT, null | a name the driver chose. **Never a card number** — see below |
| `filled_tank` | INTEGER | 0/1. Only full-to-full intervals measure economy |
| `notes` | TEXT, null | |
| `deleted_at` | INTEGER, null | |
| `created_at`, `updated_at` | INTEGER | epoch ms |

Indexed on `purchased_at`, `vehicle_id`, `deleted_at`.

**`payment_method_label` holds no payment credential.** There is no card
number, expiry, CVV or token column anywhere in this database, and no payment
processing anywhere in the app. The label is free text so that a driver
reconciling a statement knows which card a fill-up landed on, and it is checked
by `PaymentLabel` on the way in: any run of 13 or more digits is refused, as is
a run of 12 or more that passes the Luhn checksum. The refusal is deliberately
loud and asks for the last four digits instead.

## `shifts`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | UUID |
| `started_at` | INTEGER | epoch ms |
| `ended_at` | INTEGER, null | null means still running |
| `label`, `notes` | TEXT, null | |
| `home_milli_miles` | INTEGER, null | the drive home at the end. **Null is meaningful**: see below |
| `vehicle_id` | TEXT, null | |
| `deleted_at` | INTEGER, null | |
| `created_at`, `updated_at` | INTEGER | epoch ms |

Indexed on `started_at`, `deleted_at`. At most one row has a null `ended_at`;
starting a shift closes any that was left running.

`home_milli_miles` is null when the driver chose **not** to count the run home
— they treat it as commuting, or they were not going straight back. That is a
different thing from a zero-mile drive home, and the difference is preserved
all the way into the export, where the cell is left blank. Nothing is ever
estimated into this column.

The three mileage columns on `trips` plus this one are the four legs of a
delivery; only the delivery leg is paid for. See
[CALCULATIONS.md](CALCULATIONS.md) sections 5 and 8a.

## `services`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | `builtin-doordash` for the starting list, a UUID for one the driver added |
| `name` | TEXT | |
| `active` | INTEGER | 0/1. Retiring a platform keeps its history |
| `built_in` | INTEGER | 0/1. Came from the starting list |
| `sort_order` | INTEGER | |

A table rather than an enum, because a driver may work a regional platform this
app has never heard of, and a platform can rename itself. **Being listed
carries no integration of any kind.**

## `vehicles`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | UUID |
| `label` | TEXT | the driver's own name for it |
| `fuel_unit` | TEXT | `GALLONS` or `LITRES`. Only the label changes, never the arithmetic |
| `nominal_milli_mpg` | INTEGER, null | thousandths of mpg, as stated by the driver. Used only until two full tanks have been measured |
| `is_default` | INTEGER | 0/1 |
| `active` | INTEGER | 0/1 |

No plate, no VIN, no insurance number, no make or model. None of it is needed
to work out cost per mile, so none of it is asked for or stored.

## `cost_rules`

| Column | Type | Notes |
| --- | --- | --- |
| `id` | TEXT, PK | |
| `label` | TEXT | |
| `basis` | TEXT | `PER_MILE`, `PER_HOUR`, `PER_TRIP`, `FIXED_PER_PERIOD` |
| `per_mile_micro_cents` | INTEGER, null | set only for `PER_MILE` |
| `per_hour_micro_cents` | INTEGER, null | set only for `PER_HOUR` |
| `per_trip_cents` | INTEGER, null | set only for `PER_TRIP` |
| `fixed_amount_cents` | INTEGER, null | set only for `FIXED_PER_PERIOD` |
| `period` | TEXT, null | `DAY`, `WEEK`, `MONTH`, `YEAR` |
| `allocation` | TEXT | `BY_MILES`, `BY_TIME`, `BY_TRIP_COUNT` |
| `effective_from` | TEXT, null | ISO date. Null means since the beginning |
| `effective_to` | TEXT, null | ISO date, inclusive. Null means still in force |
| `vehicle_id` | TEXT, null | null means every vehicle |
| `active` | INTEGER | 0/1 |

Exactly one amount column matches the basis; the model constructor refuses any
other combination rather than ignoring a value the driver typed.

The dates are what keep history true. Raising your insurance in March means
ending the old rule in February and starting a new one, so January's profit does
not silently change.

## What is not stored

Not anywhere in this database, and no column exists for any of it:

- card numbers, expiry dates, security codes, payment tokens
- location, GPS traces, addresses, delivery destinations
- customer names or anything about a customer
- platform account names, passwords or session tokens
- a device identifier, advertising id or analytics id
- vehicle plate or VIN

## Changing the schema

1. Raise `DriverLedgerDatabase.VERSION` by one.
2. Add a migration to `MIGRATIONS` that alters the existing tables in place.
   **Never** `fallbackToDestructiveMigration`, which silently empties the
   database.
3. Make new columns nullable or give them a default.
4. Add a migration test in `app/src/androidTest`, which runs the real migration
   against a real database file.

The build writes the generated schema JSON to `app/schemas`. Commit it from
the first Android build onwards, so that a database change shows up in a pull
request diff. The folder does not exist yet, because the Android build has not
yet been run and it is the build that creates it.
