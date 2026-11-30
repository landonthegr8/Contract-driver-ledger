# Security and privacy

What this app holds is a person's income, their working hours and their
movements. This page states exactly what is kept, what is not, and where the
promises stop.

## The permissions

**The app cannot send anything anywhere.** That is the promise, and it is a
fact about the build rather than an intention.

| Permission | Status | Consequence |
| --- | --- | --- |
| `INTERNET` | **not declared** | The app cannot make a network request. It cannot send records anywhere, contact a platform, or report analytics, even by mistake. |
| `ACCESS_NETWORK_STATE` | **not declared** | It cannot even tell whether you are online. |
| `ACCESS_BACKGROUND_LOCATION` | **not declared** | It can never read your location while you are not using it. |
| Storage | **not declared** | Exporting goes through the system file picker, which reaches the one file you chose. |

### Location, which the app does ask for

Measuring a drive needs the satellites, so this is declared and used:

| Permission | Why |
| --- | --- |
| `ACCESS_FINE_LOCATION` | Measures the drive you asked it to record. |
| `ACCESS_COARSE_LOCATION` | Android 12 and later refuse a fine-location request that does not also ask for coarse, because the system offers you the choice between precise and approximate. |
| `FOREGROUND_SERVICE` | Keeps the measurement running when you switch to Maps. An app that is merely open stops receiving location the moment it is backgrounded. |
| `FOREGROUND_SERVICE_LOCATION` | Required from Android 14 for a foreground service of that type. |
| `POST_NOTIFICATIONS` | The notice shown while recording. |

Five things about how that is handled, each of which you can check in the code:

- **Nothing records unless you start it.** There is no automatic tracking, no
  geofence, no "always on". You tap to record a drive and you tap to stop.
- **`ACCESS_BACKGROUND_LOCATION` is not requested and not needed.** Recording
  always starts from a screen you are looking at, which is what Android allows
  without it. The app has no way to begin reading your location on its own.
- **No visible notice means no recording.** The documentation does not state
  plainly whether a foreground service's notification still appears when
  `POST_NOTIFICATIONS` has been refused, so the app refuses to record without
  it. There is no state in which this reads GPS with nothing on screen saying
  so. See `DriveRecorder.blockedReason`.
- **The trace is never stored.** Positions are held in memory while a drive is
  recording, turned into a single distance, and discarded. What can be saved is
  a number of miles, and only if you confirm it. Nowhere does this app keep a
  record of where you have been.
- **It still cannot leave the phone.** No `INTERNET` permission. This is the
  reason measuring mileage by GPS is safe to offer here and is not safe to
  offer in an app that can phone home.

The platform's own `LocationManager` is used rather than Google Play Services'
fused provider. The fused provider would give slightly better positions for
less battery; it would also add a Google dependency to an app that has none.

### The one entry in the merged manifest

Building the app showed exactly one `uses-permission` line in the finished APK,
and this page would be wrong not to name it:

```
com.driverledger.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
```

`androidx.core` declares that permission in its own manifest, at
`protectionLevel="signature"`, so that a broadcast receiver registered as
not-exported can still be protected on Android versions before API 33. Three
things about it:

- It is **not an Android platform permission.** The system does not define it
  and grants nothing for it. It is this app's own name, in this app's own
  namespace.
- Only code **signed with the same key** can hold it, which means only this
  app. It cannot be used by another app to reach this one's data.
- The driver is **never asked about it** and it does not appear in the app's
  permission list in Settings.

So it does not weaken anything in the table above. Nothing leaves the phone,
because there is still no way to send it.

Three checks keep all of this true rather than aspirational:

- `app/src/test/.../PermissionPolicyTest.kt` reads the **merged** manifest and
  fails if anything but that one name appears. Merged, because a library can
  quietly add one.
- A second test in the same file fails if **any** `android.permission.*`
  appears, which is the line that actually matters.
- Both workflows run `aapt2 dump badging` on the **built APK** and fail on any
  `uses-permission` other than that one exact name. A lookalike in another
  package fails too.

That name is listed explicitly in all three places rather than matched by a
pattern, so a second library arriving with its own permission still fails.

## Where the data lives

One SQLite file in the app's private storage, readable by no other app on a
non-rooted device. No account, no sign-in, no server, no sync.

## Backup, deliberately split in two

| Route | Status | Why |
| --- | --- | --- |
| Cloud backup (Google account) | **excluded** | A driver's earnings are their own business and are not copied to anyone's servers, including their own cloud account, without them asking. |
| Device-to-device transfer | **included** | Setting up a new phone from the old one is a direct move between two devices the driver holds. Losing a year of records to a broken screen is a real harm. |
| Android 11 and earlier | **nothing backed up** | Those versions cannot tell the two apart, so the cautious reading wins. |

Configured in `res/xml/data_extraction_rules.xml` and `res/xml/backup_rules.xml`.

**The consequence is the driver's to manage: a lost or broken phone loses
everything.** The app says so in the export screen and the manual, and the
export is the backup.

## Payment information

There is **no** card number, expiry, security code or payment token column
anywhere, and no payment processing in the app.

The fuel form has a "paid with" label the driver chooses, because reconciling a
statement needs to know which card a fill-up landed on. It is free text, so it
is validated by `PaymentLabel`:

- any run of **13 or more digits** is refused (the shortest real card number);
- any run of **12 or more** that passes the **Luhn checksum** is refused;
- the refusal names the problem and asks for the last four digits instead;
- control characters are stripped; the label is capped at 40 characters.

A mistyped card number fails Luhn but is still refused by the digit-run rule,
because a mistyped card is still a card number.

## Input validation

Nothing invalid reaches storage. Model constructors refuse negative pay,
negative distances, a shift that ends before it starts, a trip that finishes
before it was accepted, a cost rule carrying the wrong kind of amount. The
messages are written for a driver to read, because they are shown to one.

Reading is separately defensive. A row that cannot be turned into a valid
record raises a `StorageFailure` naming the record's id, so one damaged row
names itself instead of blanking the dashboard. A read failure is never
presented as an empty ledger.

## Imports and exports

Both go through the system file picker, so the app touches one file the driver
chose and nothing else.

An imported CSV is **untrusted input**. The reader follows RFC 4180 properly
rather than splitting on commas, so a comma in an address or a line break in a
note cannot shift every later field. A truncated quoted field is refused
outright with nothing imported. Every row either parses or is reported with its
line number and the reason; nothing is guessed. **Nothing is written until the
driver sees the result and presses Save.**

On the way out, every string is XML-escaped and characters XML cannot carry are
dropped, so a stray control character in one note cannot make a whole workbook
unopenable. There is a test that puts `\u0000`, `<script>`, quotes and
apostrophes through a note and then parses the result as XML.

The export is reported honestly: a broken stream — full disk, removed card,
cancelled save — surfaces as a failure the driver is shown. A half-written file
is never left looking like a backup.

## Release signing

No signing material is in this repository, and none ever should be.
`.gitignore` refuses `*.jks`, `*.keystore`, `*.p12`, `*.pem` and
`keystore.properties`.

The release workflow reads four repository secrets, decodes the key into the
runner's temporary directory with `umask 077`, and shreds it before the job
ends even if an earlier step failed. The decoded key is never uploaded as an
artifact. The workflow refuses to start if a secret is missing, and says which.

`assembleRelease` on a machine with no signing material produces an **unsigned**
app that Android will refuse to install, rather than failing the build. That is
deliberate: the build works everywhere, but it cannot accidentally produce
something installable and unsigned-looking-signed.

## Supply chain

`:core` has **no third-party runtime dependencies at all** — Kotlin stdlib and
`java.base` only. The spreadsheet writer was written out rather than pulled in,
which removes a multi-megabyte dependency from the attack surface as well as
from the APK.

`:app` depends only on AndroidX, Compose and Room.

Every version is pinned in `gradle/libs.versions.toml`, with a comment
recording how each was checked. The Gradle wrapper pins the distribution's
SHA-256, and the committed wrapper jar matches the checksum Gradle publishes
for 8.14.8 (`ad16bca4…37e0`) — verified, not assumed, as is the
distribution's own SHA-256.

## Limits of these claims

Stated plainly, because a security page that only lists strengths is not useful:

- **No screen has ever been looked at.** The app is built, its unit tests run
  and Android lint runs on every push, and the permission claims above are
  checked against the *merged manifest and the built APK* in CI rather than
  against the source. What has never run is anything in `app/src/androidTest`,
  which needs a device — and nobody has yet watched a human use any of it. A
  compiled, lint-clean screen is a weaker claim than a working one.
- **GPS measurement was validated against a real drive, and failed.** On 30
  Nov 2026 the app made 35.2 miles of a real 25: forty per cent over, on the
  day its own documentation promised it measured short. The cause was
  measuring distance by comparing one reported position with the last, which
  inflates every step by the position error and accumulates rather than
  cancelling. It now reads the speed the GPS reports instead, which is derived
  from Doppler shift and is unaffected by position noise; a simulation
  reproducing the failure is a permanent test. **That fix has not itself been
  driven yet**, so the figure to trust is still the one off the odometer until
  it has.
- **The database is not encrypted at rest.** It relies on Android's app
  sandbox and on whole-device encryption, which is on by default on modern
  Android. A rooted phone, or a device backup taken by someone with physical
  access and the screen lock, can read it. SQLCipher would close that gap and
  would add a dependency and a passphrase prompt; it has not been done.
- **An exported spreadsheet is not protected.** Once the file is written it is
  an ordinary file wherever the driver put it. Exporting to a cloud folder
  sends it to that cloud.
- **No independent security review has been done.** The claims here come from
  reading the code, not from an audit.
- **The no-permissions promise depends on it staying that way.** The two
  automated checks exist to catch a regression, but they can only run once the
  Android build does.

## Reporting a problem

Open an issue. Do not include real earnings data, a real payment label or an
unredacted export.
