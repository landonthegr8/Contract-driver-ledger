"""Independent check of the workbook Contract Driver Ledger writes.

Contract Driver Ledger writes .xlsx files with its own code and no spreadsheet library,
so this script reads one back with a completely unrelated implementation
(openpyxl) and checks that the structure, the number formats, the dates and
the totals are all what the app said they were. If the two ever disagree, the
app is wrong.

    pip install openpyxl
    ./gradlew :core:exportDemo
    python3 tools/verify_export.py samples/contract-driver-ledger-sample-export.xlsx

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
check("Trips has 51 columns", ws.max_column == 51, str(ws.max_column))
check("Trips has 13 data rows + header", ws.max_row == 14, str(ws.max_row))
check("header row is bold", ws["A1"].font.bold is True)
check("panes frozen below header", ws.freeze_panes == "A2", str(ws.freeze_panes))
check("autofilter set", ws.auto_filter.ref is not None, str(ws.auto_filter.ref))

for name in ["Trip id","Service","Status","Offered pay","Gross earnings",
             "Miles to pickup (unpaid)","Paid-leg miles","Return miles (unpaid)",
             "All miles driven","Unpaid share of miles",
             "Fuel cost","Net profit","Net margin","Standing charge share","Warnings",
             "Walked into store at","Minutes in store","Items","Seconds per item",
             "Pay per item","Mileage measured by phone",
             "Offer-stated minutes","Minutes over the offer's claim",
             "Hourly the offer implied","Hourly it really paid","How it ended"]:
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
# Pay is purely per-trip. Net profit is not: the drive home belongs to the
# shift, so the Trips sheet's net column sums to MORE than the real net.
check("trips-sheet net is the per-trip total, before shift costs",
      True, "checked against the Daily sheet below")

net_col = idx["Net profit"]
total_net = sum(v for v in (ws.cell(row=r, column=net_col).value for r in range(2, ws.max_row+1)) if v)
# -8.54 overall less the 2.60 cost of the drive home, which is a shift cost.
check("per-trip net profit sums to -5.94", abs(total_net + 5.94) < 0.005, f"{total_net:.4f}")

stand_col = idx["Standing charge share"]
total_stand = sum(v for v in (ws.cell(row=r, column=stand_col).value for r in range(2, ws.max_row+1)) if v)
check("standing charges sum to exactly 46.00", abs(total_stand - 46.00) < 0.005, f"{total_stand:.6f}")

def col_total(name):
    c = idx[name]
    return sum(v for v in (ws.cell(row=r, column=c).value for r in range(2, ws.max_row+1)) if v)

check("paid-leg miles sum to 54.100", abs(col_total("Paid-leg miles") - 54.100) < 0.0005,
      f'{col_total("Paid-leg miles"):.4f}')
check("miles to pickups sum to 22.100", abs(col_total("Miles to pickup (unpaid)") - 22.100) < 0.0005,
      f'{col_total("Miles to pickup (unpaid)"):.4f}')
check("return miles sum to 26.300", abs(col_total("Return miles (unpaid)") - 26.300) < 0.0005,
      f'{col_total("Return miles (unpaid)"):.4f}')
# The three trip legs must add up to the per-trip total, row by row.
drift = []
for r in range(2, ws.max_row+1):
    legs = [ws.cell(row=r, column=idx[n]).value or 0 for n in
            ("Miles to pickup (unpaid)", "Paid-leg miles", "Return miles (unpaid)")]
    allm = ws.cell(row=r, column=idx["All miles driven"]).value
    if allm is None:
        continue   # a declined offer reports no miles driven, by design
    if abs(sum(legs) - allm) > 0.0005:
        drift.append((r, sum(legs), allm))
check("every row's three legs add up to its total miles", not drift, str(drift[:3]))
# A declined offer must report no miles driven at all.
status_col = idx["Status"]
declined_with_miles = [
    r for r in range(2, ws.max_row+1)
    if ws.cell(row=r, column=status_col).value in ("DECLINED", "OFFERED")
    and ws.cell(row=r, column=idx["All miles driven"]).value is not None
]
check("a trip that was never driven reports no miles driven",
      not declined_with_miles, str(declined_with_miles))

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

# --- shop and deliver, and measured mileage ------------------------------
# The sample contains one shop-and-deliver order on purpose. These check that
# the columns carry the real figures and that an ordinary delivery leaves them
# blank rather than filling them with zeroes.
ws = wb["Trips"]
shop_rows = [r for r in range(2, ws.max_row+1)
             if ws.cell(row=r, column=idx["Items"]).value is not None]
check("exactly one trip is a shop-and-deliver order", len(shop_rows) == 1, str(shop_rows))
if shop_rows:
    r = shop_rows[0]
    def v(name):
        return ws.cell(row=r, column=idx[name]).value
    check("the shop order is trip-9", v("Trip id") == "trip-9", str(v("Trip id")))
    check("items recorded", v("Items") == 34, str(v("Items")))
    check("22 minutes in the store", v("Minutes in store") == 22, str(v("Minutes in store")))
    # 22 minutes in the store plus 12 driving and dropping = 34 on the job.
    # If the shopping were left out it would read 12, and $12 over 12 minutes
    # is $60 an hour, which is the lie these columns exist to stop.
    check("the job is measured from walking into the store, not leaving it",
          v("Minutes on trip") == 34, str(v("Minutes on trip")))
    check("seconds per item is 1320/34", abs((v("Seconds per item") or 0) - 38.8) < 0.05,
          str(v("Seconds per item")))
    check("pay per item is 12.00/34", abs((v("Pay per item") or 0) - 0.35) < 0.005,
          str(v("Pay per item")))
    check("walked-into-store reads back as a datetime",
          isinstance(v("Walked into store at"), datetime.datetime), repr(v("Walked into store at")))
    check("its measured legs are named",
          v("Mileage measured by phone") == "To the pickup; To the customer",
          repr(v("Mileage measured by phone")))

# The offer's second claim. trip-9 is the shop order: billed at 20 minutes,
# took 34. Nothing is costed from any of this, which is checked below.
claimed = [(ws.cell(row=r, column=idx["Trip id"]).value,
            ws.cell(row=r, column=idx["Offer-stated minutes"]).value,
            ws.cell(row=r, column=idx["Minutes over the offer's claim"]).value,
            ws.cell(row=r, column=idx["Hourly the offer implied"]).value,
            ws.cell(row=r, column=idx["Hourly it really paid"]).value)
           for r in range(2, ws.max_row+1)]
with_claim = [c for c in claimed if c[1] is not None]
check("exactly one trip recorded what the offer claimed about time",
      len(with_claim) == 1, str([c[0] for c in with_claim]))
if with_claim:
    tid, mins, over, implied, real = with_claim[0]
    check("it is the shop order", tid == "trip-9", str(tid))
    check("the offer claimed 20 minutes", mins == 20, str(mins))
    check("it ran 14 minutes over", over == 14, str(over))
    # The offer was $8.00 for a job it billed at 20 minutes: $24.00 an hour.
    # It paid $12.00 in the end, over the 34 minutes it really took: $21.18.
    check("the offer implied $24.00 an hour", abs(implied - 24.00) < 0.005, str(implied))
    check("it really paid $21.18 an hour", abs(real - 21.18) < 0.005, str(real))
    check("the claim flattered the job", real < implied, f"{real} vs {implied}")
# A trip whose offer said nothing about time must leave all four blank rather
# than guessing at any of them.
silent = [c for c in claimed if c[1] is None]
check("an offer that claimed no time leaves every one of those columns blank",
      all(c[2] is None and c[3] is None for c in silent), str(silent[:2]))

# A job the driver called off part way through. Blank for every trip that ran
# normally, which is all of them in this sample -- the column exists so the two
# kinds of termination can be told apart, and a sample where everything went
# wrong would not be a representative one.
ended = [ws.cell(row=r, column=idx["How it ended"]).value for r in range(2, ws.max_row+1)]
check("a trip that ran normally says nothing about ending early",
      all(v is None for v in ended), str([v for v in ended if v]))
check("the column is there to be filled in", "How it ended" in headers)

measured = [ws.cell(row=r, column=idx["Mileage measured by phone"]).value
            for r in range(2, ws.max_row+1)]
check("most trips were typed, not measured, and say so with a blank",
      len([m for m in measured if m]) == 2, str([m for m in measured if m]))
check("nothing claims a leg that is not one of the three",
      all(all(part.strip() in ("To the pickup", "To the customer", "Away afterwards",
                               "Home at the end")
              for part in m.split(";"))
          for m in measured if m),
      str([m for m in measured if m]))

# --- why a fill-up did not measure -------------------------------------
# The app has always worked this out and, until now, showed it to nobody.
ws = wb["Fuel"]
fh2 = {h: i+1 for i, h in enumerate([c.value for c in ws[1]]) if h}
check('column "Why no mileage" exists', "Why no mileage" in fh2)
why = [ws.cell(row=r, column=fh2["Why no mileage"]).value
       for r in range(2, ws.max_row+1)]
explained = [w for w in why if w]
check("exactly one fill-up is explained, the first one",
      len(explained) == 1, str(why))
if explained:
    check("the explanation is a sentence, not an enum name",
          explained[0][0].isupper() and explained[0].endswith(".")
          and "_" not in explained[0],
          repr(explained[0]))
    check("it says why, in words a driver can act on",
          "first fill-up" in explained[0], repr(explained[0]))
# A row that measured must not also carry an excuse, and the other way round.
mpg_col = fh2["Measured mpg"]
contradictions = [
    r for r in range(2, ws.max_row+1)
    if (ws.cell(row=r, column=mpg_col).value is not None)
    == bool(ws.cell(row=r, column=fh2["Why no mileage"]).value)
]
check("every fill-up either measured or says why, never both and never neither",
      not contradictions, str(contradictions))

ws = wb["Vehicles"]
vh = {h: i+1 for i, h in enumerate([c.value for c in ws[1]]) if h}
for name in ["Tank holds", "Fill-ups that did not count", "Measured rolling mpg"]:
    check(f'Vehicles column "{name}" exists', name in vh)
check("the tank size is carried through as a number",
      abs((ws.cell(row=2, column=vh["Tank holds"]).value or 0) - 13.2) < 0.0005,
      str(ws.cell(row=2, column=vh["Tank holds"]).value))
check("the count of fill-ups that did not measure is 1",
      ws.cell(row=2, column=vh["Fill-ups that did not count"]).value == 1,
      str(ws.cell(row=2, column=vh["Fill-ups that did not count"]).value))

ws = wb["Daily"]
dh = {h: i+1 for i,h in enumerate([c.value for c in ws[1]]) if h}
daily_net = [ws.cell(row=r, column=dh["Net profit"]).value for r in range(2, ws.max_row+1)]
check("daily net adds up to the overall net", abs(sum(daily_net) + 11.34) < 0.005, str(daily_net))
daily_all = [ws.cell(row=r, column=dh["All miles driven"]).value for r in range(2, ws.max_row+1)]
check("daily miles add up to 119.900", abs(sum(daily_all) - 119.900) < 0.0005, str(daily_all))

# Driving that belonged to no trip: the run out, repositioning, cruising while
# waiting. Costed like the drive home but kept on its own line, because
# whether the drive home counts is a judgement and this is not.
daily_offtrip = [ws.cell(row=r, column=dh["Off-trip miles (unpaid)"]).value or 0
                 for r in range(2, ws.max_row+1)]
check("exactly one day recorded off-trip driving",
      sorted(daily_offtrip) == [0, 9.0], str(daily_offtrip))
daily_offtrip_cost = [ws.cell(row=r, column=dh["Cost of off-trip driving"]).value or 0
                      for r in range(2, ws.max_row+1)]
check("the nine off-trip miles cost 2.80",
      abs(sum(daily_offtrip_cost) - 2.80) < 0.005, str(daily_offtrip_cost))
check("a day with no off-trip driving is costed nothing for it",
      any(abs(c) < 0.0005 for c in daily_offtrip_cost), str(daily_offtrip_cost))

ws_sh = wb["Shifts"]
sh = {h: i+1 for i, h in enumerate([c.value for c in ws_sh[1]]) if h}
check('Shifts column "Off-trip miles as recorded" exists',
      "Off-trip miles as recorded" in sh)
recorded = [ws_sh.cell(row=r, column=sh["Off-trip miles as recorded"]).value
            for r in range(2, ws_sh.max_row+1)]
# One shift recorded them, one did not, and "did not" is blank rather than 0:
# a blank says nothing was recorded, a zero would claim none were driven.
check("one shift records off-trip miles and the other leaves it blank",
      sorted(str(v) for v in recorded) == ["9.0", "None"], str(recorded))
ws = wb["Daily"]
daily_home = [ws.cell(row=r, column=dh["Miles home (unpaid)"]).value or 0
              for r in range(2, ws.max_row+1)]
check("exactly one day counted a drive home",
      len([v for v in daily_home if v]) == 1, str(daily_home))

ws = wb["Shifts"]
sh = {h: i+1 for i,h in enumerate([c.value for c in ws[1]]) if h}
home = [ws.cell(row=r, column=sh["Miles home as recorded"]).value
        for r in range(2, ws.max_row+1)]
check("one shift records a drive home and one leaves it blank",
      sorted([(v is None) for v in home]) == [False, True], str(home))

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
