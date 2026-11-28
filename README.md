# Contract Driver Ledger

An Android app for independent delivery drivers. It records the offers you are
sent, works out what each trip really cost you to do, and tells you what you
actually kept — then hands you the whole lot as a spreadsheet.

Everything stays on your phone. **There is no internet permission**, so the app
has no way to send your records anywhere even if it wanted to — no platform, no
analytics, no server, not by accident. No storage permission either: exporting
goes through the system file picker, which reaches the one file you chose.

It does ask for **location**, and only to measure a drive you start recording
yourself. That is a real permission and it is listed and explained in
[docs/SECURITY.md](docs/SECURITY.md) rather than glossed over. Having no way to
transmit is what makes it safe to offer: a trace of everywhere you drove cannot
leave the phone.

---

## Get the app

**→ [Download the latest release](../../releases/latest)**

Pick the `.apk` file to install on a phone directly, or the `.aab` if you are
uploading to Google Play.

No release has been published yet.

**No computer?** You do not need one. GitHub builds the app for you and your
phone installs it from a web page: Actions tab → **Build for my phone** → Run
workflow → open Releases → tap the `.apk`.
[docs/SETUP.md section 0](docs/SETUP.md) has the steps, including how to make
your own signing key from Termux on the phone.

**On a computer**, [docs/SETUP.md](docs/SETUP.md) walks through building and
signing from scratch, written for someone who has not done it before. The short
version:

```bash
git clone <this repository>
cd driverledger
./gradlew :core:test          # checks the money arithmetic; needs no Android SDK
./gradlew :app:assembleDebug  # builds an installable app; needs the Android SDK
```

The debug app lands in `app/build/outputs/apk/debug/`.

---

## What it does

**Records what you were offered, not just what you were paid.** Every offer
goes in, including the ones you turn down. That is what produces an acceptance
rate, and what shows you when a platform's offers are getting worse.

**Counts every mile, not just the paid one.** A delivery is up to four drives:
to the store, to the customer, away again, and home at the end. Platforms pay
for one of them. All four are recorded separately and costed identically, and
the app shows you what share of your driving nobody paid for — in the sample
data it is over half. The drive home is optional, because whether commuting
counts is your call, not an app's.

**Measures your real fuel cost.** Enter fill-ups with the pump price, the
quantity and the odometer, and the app works out your actual miles per gallon
from the distance between two full tanks — then prices every trip from that.
Until it has two full tanks to measure between, it says so on every trip
rather than quietly using a guess.

**Counts the costs nobody sees going out.** Tyres, servicing, the value the car
loses every mile, the insurance you owe whether you drive or not. You set the
figures; the app starts with obvious placeholders labelled "edit me", because a
number invented by an app is not evidence.

**Separates the glance from the detail.** One screen answers "how is tonight
going". A different screen holds every record with every figure. Nothing asks
you to do two jobs at once.

**Tells you when it does not know.** A trip with no mileage entered says so. A
fuel figure based on a number you typed rather than one the app measured says
so. A rate it cannot work out shows a dash, never a zero.

**Exports everything.** One file, ten sheets, every recorded value and every
calculated one side by side — plus a sheet explaining in plain words how each
figure was worked out, so the file still makes sense in a year.

## What it does not do

**It does not connect to DoorDash, Uber Eats, Grubhub or anyone else.** No
delivery platform offers drivers a documented, authorised way for an app to
read their trips. Anything that claims to is reading your screen, holding your
password, or guessing — so this app does none of it. You type an offer in a few
seconds, or import a CSV you downloaded yourself.

**It does not track you.** Mileage is typed, read off the odometer, or measured
for one drive at a time that you start and stop yourself, with a notice on
screen the whole time. There is no background location permission, so the app
cannot read where you are unless you are using it, and the positions are turned
into a distance and thrown away rather than stored.

**It does not store card details.** The fuel form has a "paid with" label you
choose — "Visa ...4821", "Fuel card", "Cash". It refuses anything that looks
like a full card number.

**It does not back up to the cloud.** Your earnings are not copied to anyone's
servers, not even your own Google account. Exporting a spreadsheet is how a
copy leaves the phone, and you choose when. Setting up a new phone directly
from your old one does bring the records across.

---

## Repository layout

```
core/     every calculation, plain Kotlin, no Android. Builds and tests anywhere.
app/      the Android application: Compose screens, Room storage.
docs/     architecture, data model, calculation rules, user manual, setup.
samples/  sample records and a sample export. No real personal information.
tools/    verify_export.py — reads an export back with an unrelated library.
```

The split is the important part. All the money arithmetic lives in `core`,
which has no Android dependencies at all, so it can be built and tested on any
machine with a JDK — no Android SDK, no emulator, no phone. That is why the
figures can be verified by anyone, and it is why `./gradlew :core:test` is the
first command in this README.

## Documentation

| Document | What is in it |
| --- | --- |
| [docs/SETUP.md](docs/SETUP.md) | Build it, sign it, install it, back it up, and what to do when something breaks. Written for a beginner. |
| [docs/USER_MANUAL.md](docs/USER_MANUAL.md) | How to use the app, screen by screen. |
| [docs/CALCULATIONS.md](docs/CALCULATIONS.md) | Every formula, every rounding rule, every allocation rule. |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How the code is arranged and why. |
| [docs/DATA_MODEL.md](docs/DATA_MODEL.md) | Every table and column. |
| [docs/SECURITY.md](docs/SECURITY.md) | What is stored, what is not, and the limits of the promises above. |

## Checks

| Check | Command |
| --- | --- |
| The money arithmetic | `./gradlew :core:test` |
| The export, read back by another library | `./gradlew :core:exportDemo && python3 tools/verify_export.py samples/contract-driver-ledger-sample-export.xlsx` |
| App unit tests | `./gradlew :app:testDebugUnitTest` |
| Static analysis | `./gradlew :app:lintDebug` |
| Tests on a connected phone | `./gradlew :app:connectedDebugAndroidTest` |

GitHub Actions runs the first four on every push. See
[.github/workflows/ci.yml](.github/workflows/ci.yml).

## Licence

MIT. See [LICENSE](LICENSE).
