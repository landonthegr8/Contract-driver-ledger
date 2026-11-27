# Sample files

Nothing in this folder describes a real person. The names are platform names,
the timestamps are fixed dates in November 2026, and there are no addresses,
no customer names, no card details and no location data of any kind.

| File | What it is |
| --- | --- |
| `sample-trips.csv` | A small CSV in the shape the importer reads, for trying the import screen. Its columns are already named the way the importer expects, so the mapping screen fills itself in. |
| `driverledger-sample-export.xlsx` | A full export produced from the built-in sample records. Regenerate it with `./gradlew :core:exportDemo`. |

The records behind the export live in
`core/src/main/kotlin/com/driverledger/core/demo/DemoData.kt`. They are used by
the test suite as well, which is why their timestamps are fixed rather than
relative to today: the same figures come out on any machine, on any day.

Totals in the sample export, all checked by hand and by the test suite:

| Figure | Value |
| --- | --- |
| Offered pay | $90.20 |
| Paid to the driver | $74.60 |
| Fuel | $5.70 |
| All direct costs | $19.48 |
| Share of standing charges | $46.00 |
| Kept after costs | $9.12 |
| Miles driven | 54.1 |
| Miles the offers claimed | 49.5 |
