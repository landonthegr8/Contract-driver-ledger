# Sample files

Nothing in this folder describes a real person. The names are platform names,
the timestamps are fixed dates in November 2026, and there are no addresses,
no customer names, no card details and no location data of any kind.

| File | What it is |
| --- | --- |
| `sample-trips.csv` | A small CSV in the shape the importer reads, for trying the import screen. Its columns are already named the way the importer expects, so the mapping screen fills itself in. |
| `contract-driver-ledger-sample-export.xlsx` | A full export produced from the built-in sample records. Regenerate it with `./gradlew :core:exportDemo`. |

The records behind the export live in
`core/src/main/kotlin/com/driverledger/core/demo/DemoData.kt`. They are used by
the test suite as well, which is why their timestamps are fixed rather than
relative to today: the same figures come out on any machine, on any day.

Totals in the sample export, all checked by hand, by the test suite, and by
`tools/verify_export.py` reading the file back with openpyxl:

| Figure | Value |
| --- | --- |
| Offered pay | $90.20 |
| Paid to the driver | $74.60 |
| Fuel | $10.78 |
| All direct costs | $19.48 trip costs + $14.99 on the unpaid legs = $34.47 |
| Share of standing charges | $46.00 |
| Cost of the one counted drive home | $2.60 |
| **Kept after costs** | **−$8.47** |

And the mileage, which is the point of the sample:

| Leg | Miles | Paid? |
| --- | --- | --- |
| To the pickups | 22.1 | no |
| The deliveries | 54.1 | yes |
| Away again | 26.3 | no |
| Home, on the one night it was counted | 8.4 | no |
| **All driving** | **110.9** | — |
| What the offers claimed | 49.5 | — |

**51.2% of the driving was unpaid.** Costed on the delivery legs alone the
weekend clears $9.12; counted honestly it loses $8.47. Same pay, same offers —
the difference is 56.8 miles of fuel and wear that nobody paid for.

The two shifts deliberately differ: Friday went straight home and counted the
8.4 miles, Saturday stopped for shopping and left it blank. Both are realistic
and the app treats blank as "not counted" rather than as zero.
