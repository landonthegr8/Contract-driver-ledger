"""Independent check of the workbook DriverLedger writes.

DriverLedger writes .xlsx files with its own code and no spreadsheet library,
so this script reads one back with a completely unrelated implementation
(openpyxl) and checks that the structure, the number formats, the dates and
the totals are all what the app said they were. If the two ever disagree, the
app is wrong.

    pip install openpyxl
    ./gradlew :core:exportDemo
    python3 tools/verify_export.py samples/driverledger-sample-export.xlsx

Exits non-zero if any check fails, so it can be used in CI.
"""
import sys, datetime
from decimal import Decimal
import openpyxl

path = sys.argv[1]
wb = openpyxl.load_workbook(path, data_only=True)
print("openpyxl version:", openpyxl.__version__)
print("opened OK:", path)
print("sheets:", wb.sheetnames)
print()

fails = []
def check(label, cond, detail=""):
    print(("  PASS  " if cond else "  FAIL  ") + label + (("  -- " + detail) if detail else ""))
    if not cond:
        fails.append(label)

expected = ["Trips","Fuel","Shifts","Daily","Weekly","Monthly","By service",
            "Operating costs","Vehicles","How numbers were worked out"]
check("all expected sheets present and in order", wb.sheetnames == expected, str(wb.sheetnames))

ws = wb["Trips"]
print(f"\nTrips: dims={ws.dimensions} max_row={ws.max_row} max_col={ws.max_column}")
headers = [c.value for c in ws[1]]
check("Trips has 37 columns", ws.max_column == 37, str(ws.max_column))
check("Trips has 13 data rows + header", ws.max_row == 14, str(ws.max_row))
check("header row is bold", ws["A1"].font.bold is True)
check("panes frozen below header", ws.freeze_panes == "A2", str(ws.freeze_panes))
check("autofilter set", ws.auto_filter.ref is not None, str(ws.auto_filter.ref))

for name in ["Trip id","Service","Status","Offered pay","Gross earnings","Actual miles",
             "Fuel cost","Net profit","Net margin","Standing charge share","Warnings"]:
    check(f'column "{name}" exists', name in headers)

idx = {h: i+1 for i, h in enumerate(headers) if h}

# Money must be a real number, not text.
gross_col = idx["Gross earnings"]
vals = [ws.cell(row=r, column=gross_col).value for r in range(2, ws.max_row+1)]
check("gross earnings are numeric", all(isinstance(v,(int,float)) or v is None for v in vals),
      str([type(v).__name__ for v in vals]))
check("gross earnings carry a currency format",
      '"$"' in (ws.cell(row=2, column=gross_col).number_format or ""),
      ws.cell(row=2, column=gross_col).number_format)

# The money total must match what the app reported.
total_gross = sum(v for v in vals if v)
check("gross earnings sum to 74.60", abs(total_gross - 74.60) < 0.005, f"{total_gross:.4f}")

net_col = idx["Net profit"]
total_net = sum(v for v in (ws.cell(row=r, column=net_col).value for r in range(2, ws.max_row+1)) if v)
check("net profit sums to 9.12", abs(total_net - 9.12) < 0.005, f"{total_net:.4f}")

stand_col = idx["Standing charge share"]
total_stand = sum(v for v in (ws.cell(row=r, column=stand_col).value for r in range(2, ws.max_row+1)) if v)
check("standing charges sum to exactly 46.00", abs(total_stand - 46.00) < 0.005, f"{total_stand:.6f}")

miles_col = idx["Actual miles"]
total_miles = sum(v for v in (ws.cell(row=r, column=miles_col).value for r in range(2, ws.max_row+1)) if v)
check("actual miles sum to 54.100", abs(total_miles - 54.100) < 0.0005, f"{total_miles:.4f}")

# Dates must come back as real datetimes, not strings.
d = ws.cell(row=2, column=idx["Offered at"]).value
check("offer time reads back as a datetime", isinstance(d, datetime.datetime), f"{d!r} ({type(d).__name__})")
iso = ws.cell(row=2, column=idx["Offered at (UTC, ISO 8601)"]).value
check("ISO UTC column is text ending in Z", isinstance(iso,str) and iso.endswith("Z"), repr(iso))
if isinstance(d, datetime.datetime) and isinstance(iso, str):
    utc = datetime.datetime.fromisoformat(iso.replace("Z","+00:00"))
    local_from_utc = utc.astimezone(datetime.timezone(datetime.timedelta(hours=-7)))
    check("local date column agrees with the UTC column",
          d.replace(tzinfo=None) == local_from_utc.replace(tzinfo=None),
          f"local={d} utc={iso}")

# Percentages. Row 2 may be an undecided offer whose margin is genuinely
# blank, so find a row that actually carries a margin.
margin_rows = [r for r in range(2, ws.max_row+1)
               if ws.cell(row=r, column=idx["Net margin"]).value is not None]
check("some trips carry a net margin", len(margin_rows) > 0, str(len(margin_rows)))
if margin_rows:
    mcell = ws.cell(row=margin_rows[0], column=idx["Net margin"])
    check("net margin uses a percent format", "%" in (mcell.number_format or ""),
          mcell.number_format)
    check("net margin is a fraction between -5 and 5, not a pre-multiplied percent",
          isinstance(mcell.value,(int,float)) and -5 < mcell.value < 5, repr(mcell.value))
    check("net margin cell is blank where nothing was earned",
          ws.cell(row=2, column=idx["Net margin"]).value is None,
          repr(ws.cell(row=2, column=idx["Net margin"]).value))

# The deleted trip must be absent.
ids = [ws.cell(row=r, column=idx["Trip id"]).value for r in range(2, ws.max_row+1)]
check("deleted trip-14 is absent", "trip-14" not in ids, str(ids))
check("13 live trips exported", len([i for i in ids if i]) == 13, str(len(ids)))

# A trip carrying a warning must say so in words.
warn_col = idx["Warnings"]
warnings = [ws.cell(row=r, column=warn_col).value for r in range(2, ws.max_row+1)]
check("at least one trip carries a readable warning",
      any(isinstance(w,str) and len(w) > 10 for w in warnings),
      str([w for w in warnings if w][:2]))

ws = wb["Fuel"]
print(f"\nFuel: max_row={ws.max_row} max_col={ws.max_column}")
fh = {h: i+1 for i,h in enumerate([c.value for c in ws[1]]) if h}
check("Fuel has 3 receipts", ws.max_row == 4, str(ws.max_row))
mpg = [ws.cell(row=r, column=fh["Measured mpg"]).value for r in range(2, ws.max_row+1)]
check("two receipts have a measured mpg, the first does not",
      len([m for m in mpg if m]) == 2, str(mpg))
check("payment labels hold no long digit runs",
      all(not any(ch.isdigit() for ch in str(v or "")[:-4]) or len(str(v or "")) < 13
          for v in (ws.cell(row=r, column=fh["Payment label"]).value for r in range(2, ws.max_row+1))),
      "labels: " + str([ws.cell(row=r, column=fh["Payment label"]).value for r in range(2, ws.max_row+1)]))

ws = wb["Daily"]
dh = {h: i+1 for i,h in enumerate([c.value for c in ws[1]]) if h}
daily_net = [ws.cell(row=r, column=dh["Net profit"]).value for r in range(2, ws.max_row+1)]
check("daily net adds up to the overall net", abs(sum(daily_net) - 9.12) < 0.005, str(daily_net))

ws = wb["How numbers were worked out"]
check("method sheet explains the fuel rule",
      any("tank" in str(c.value).lower() for row in ws.iter_rows() for c in row))
check("method sheet states there are no integrations",
      any("no network access" in str(c.value) for row in ws.iter_rows() for c in row))

print()
if fails:
    print(f"{len(fails)} CHECK(S) FAILED:")
    for f in fails: print("  -", f)
    sys.exit(1)
print("ALL WORKBOOK CHECKS PASSED")
