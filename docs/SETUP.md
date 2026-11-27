# Setting it up, start to finish

Written for someone who has not built an Android app before. Every command is
one you can copy. If a step fails, the troubleshooting section at the end lists
the failures that actually happen and what to do about each.

---

## Honest status first: what has and has not been built

This matters more than anything else on this page, so it is at the top.

| Part | Status |
| --- | --- |
| The calculation core (`core/`) — all money, mileage, profit and spreadsheet code | **Built and tested.** 201 tests, all passing, on Kotlin 2.2.21 and Gradle 9.9.2. |
| The exported spreadsheet | **Produced and verified**, including being read back by openpyxl, an unrelated library. |
| The Android app (`app/`) — screens, database, export plumbing | **Written but never compiled.** See below. |
| An installable `.apk` | **Never produced.** |

The Android half needs the Android SDK and the Android Gradle plugin, both of
which are served from `dl.google.com`. The environment this repository was
authored in could not reach that host, so the `app/` module has never been
compiled, no APK has ever been built, and the instrumented tests have never
run.

Everything about the Android module — its dependency versions, its plugin
configuration, its API usage — was taken from official documentation on
2026-11-27 rather than from a successful build. The version catalogue
(`gradle/libs.versions.toml`) records, line by line, which versions were
verified by building, which were verified to exist, and which came only from
documentation.

**So the first time you run the Android build is the first time it has ever
been run.** Expect to fix something. The troubleshooting section covers the
failures that are most likely, and the `:core` tests will keep passing
regardless, so you can always tell a toolchain problem from a logic one.

One check was built specially to narrow this gap:
`core/src/test/kotlin/com/driverledger/core/AppFacingApiTest.kt` calls every
single `core` function, property and overload that the app module uses, with
the same argument types. It compiles and passes. So the boundary between the
two modules is verified even though the app itself is not.

---

## 0. No computer? Build it on GitHub instead

You do not need a PC to build or install this app. GitHub's servers compile it
for you, and your phone installs the result from a web page. Everything below
is done in a phone browser.

### Already set up

The code lives at
[github.com/landonthegr8/Contract-driver-ledger](https://github.com/landonthegr8/Contract-driver-ledger).
Nothing further to do: the workflows below are already in the repository and
run on GitHub's machines.

### Every time you want the app

1. Open the repository on github.com, go to the **Actions** tab.
2. Choose **Build for my phone** in the left-hand list.
3. Press **Run workflow**, then the green **Run workflow** button.
4. Wait a few minutes. When it finishes, open **Releases** (on the repository's
   front page). The newest one has a `.apk` file.
5. **Tap the `.apk`.** Android asks whether to allow installing from your
   browser — say yes — and then installs it.

That is the whole loop. No cable, no computer, no Android Studio.

> **"App not installed", or "update incompatible"?** Uninstall the copy you
> already have, then tap the file again. Each phone build is signed with a
> throwaway key that GitHub generates fresh, so Android will not accept a new
> one as an update of the old one. The next section fixes that for good.

### Making your own signing key, from the phone

Do this once and builds will update in place instead of needing an uninstall,
and you will be able to put the app on Google Play. You need
[Termux](https://termux.dev) — the same app Quillorian runs in.

```bash
pkg update && pkg install openjdk-17

keytool -genkeypair -v \
  -keystore ~/driverledger-release.jks \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -alias driverledger
```

It asks for a password twice, then a few details about you; a name and a
country are enough. **Write the password down somewhere you will still have in
five years.** Lose it and you can never publish an update to the same app
again — people have to uninstall and start over.

Now get the key onto the clipboard so you can paste it into GitHub:

```bash
pkg install termux-api          # also install the Termux:API app from F-Droid
base64 -w0 ~/driverledger-release.jks | termux-clipboard-set
```

Then in the phone browser, on your repository: **Settings → Secrets and
variables → Actions → New repository secret**, and add these four:

| Name | Value |
| --- | --- |
| `DRIVERLEDGER_KEYSTORE_BASE64` | paste the clipboard |
| `DRIVERLEDGER_STORE_PASSWORD` | the password you chose |
| `DRIVERLEDGER_KEY_ALIAS` | `driverledger` |
| `DRIVERLEDGER_KEY_PASSWORD` | the same password |

Keep `~/driverledger-release.jks` in Termux and copy it somewhere safe as well.
It is the identity of your app.

After that, use the **Release** workflow rather than **Build for my phone**. A
manual run of it defaults to a dry run that builds and checks the signature
without publishing anything, so you can confirm it works before anything goes
public.

## 1. What you need

| Thing | Version | How to check |
| --- | --- | --- |
| A JDK | **17 or newer** | `java -version` |
| Git | any | `git --version` |
| Android SDK | platform 36, build-tools 36 | comes with Android Studio |

You do **not** need to install Gradle. The repository carries a wrapper
(`./gradlew`) which downloads the exact right version — 9.9.2 — the first time
you run it. Its checksum is pinned in
`gradle/wrapper/gradle-wrapper.properties`, so a tampered download is refused.

The easiest way to get the Android SDK is [Android
Studio](https://developer.android.com/studio). Install it, open it once, and
let it finish its first-run setup. That installs the SDK and sets everything
up.

### Only want to check the arithmetic?

Then you need **nothing but a JDK**. This works on any machine, with no Android
SDK at all:

```bash
./gradlew :core:test
```

That runs all 201 calculation tests. The app module is skipped automatically
when no SDK is present, and a line in the output says so. This is the
single most useful command in the repository.

## 2. Get the code

```bash
git clone <this repository's URL>
cd driverledger
```

## 3. Point the build at your SDK

If you installed Android Studio and opened the project in it once, this is
already done. Otherwise create a file called `local.properties` in the project
root:

```properties
sdk.dir=/home/you/Android/Sdk
```

On macOS that path is usually `/Users/you/Library/Android/sdk`; on Windows,
`C:\\Users\\you\\AppData\\Local\\Android\\Sdk`.

`local.properties` is in `.gitignore` and must never be committed — it is
specific to your machine.

You can also set the `ANDROID_HOME` environment variable instead. The build
checks `local.properties` first, then `ANDROID_HOME`, then `ANDROID_SDK_ROOT`.

## 4. Build the app

```bash
./gradlew :app:assembleDebug
```

The first run downloads Gradle and every dependency, and takes a few minutes.
Later runs are much quicker.

The app lands here:

```
app/build/outputs/apk/debug/app-debug.apk
```

That file is installable. It is signed with a throwaway debug key that Android
Studio generates, which is fine for your own phone and useless for anything
else.

## 5. Put it on your phone

### The simple way: a cable

1. On the phone: **Settings → About phone**, tap **Build number** seven times.
   You now have Developer options.
2. **Settings → System → Developer options → USB debugging**, turn it on.
3. Plug the phone in. It will ask whether to trust the computer. Say yes.
4. Then:

```bash
adb devices                                          # confirms the phone is seen
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`adb` lives in `<your SDK>/platform-tools/`.

### The other way: copy the file

Copy the `.apk` onto the phone however you like, tap it in the phone's Files
app, and allow installing from that app when asked. Android will warn you that
the file comes from an unknown source; that warning is correct, and the reason
to trust this one is that you built it yourself.

## 6. Make a proper signed release

A debug app expires and cannot be updated in place or put on Google Play. For
anything beyond your own phone you need your own signing key.

**Your signing key is the identity of your app.** If you lose it you cannot
ever publish an update to the same app — users have to uninstall and start
again. Back it up somewhere you will still have in five years.

### Create the key

```bash
keytool -genkeypair -v \
  -keystore driverledger-release.jks \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -alias driverledger
```

It asks for a password twice and then some details about you. The details end
up inside the certificate; a name and a country are enough.

**Put `driverledger-release.jks` somewhere outside this repository.**
`.gitignore` already refuses `*.jks`, `*.keystore` and `keystore.properties`,
but the only real safeguard is keeping it out of the folder.

### Build with it, locally

Create `keystore.properties` in the project root — it is gitignored:

```properties
storeFile=/home/you/keys/driverledger-release.jks
storePassword=the password you chose
keyAlias=driverledger
keyPassword=the password you chose
```

Then:

```bash
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

Check it really is signed:

```bash
"$ANDROID_HOME"/build-tools/*/apksigner verify --verbose --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

If no key is configured, `assembleRelease` still works but produces an
**unsigned** app, which Android will refuse to install. That is deliberate: the
build does not fail on a machine with no signing material, it just cannot
produce something installable.

### Build it on GitHub instead

`.github/workflows/release.yml` builds and signs a release, verifies the
signature, and attaches the files to a GitHub release. **No credentials are in
this repository**; the workflow reads four repository secrets.

Add them under **Settings → Secrets and variables → Actions → New repository
secret**:

| Secret | Value |
| --- | --- |
| `DRIVERLEDGER_KEYSTORE_BASE64` | your `.jks` file, base64 encoded |
| `DRIVERLEDGER_STORE_PASSWORD` | the keystore password |
| `DRIVERLEDGER_KEY_ALIAS` | `driverledger` |
| `DRIVERLEDGER_KEY_PASSWORD` | the key password |

Encode the keystore like this:

```bash
base64 -w0 driverledger-release.jks            # Linux
base64 -i driverledger-release.jks | tr -d '\n'   # macOS
```

Then either push a version tag:

```bash
git tag v1.0.0
git push origin v1.0.0
```

…or go to the **Actions** tab, choose **Release**, and press **Run workflow**.
A manual run defaults to a **dry run**: it builds, signs and verifies, but
publishes nothing. Untick the box when you actually want a release published.

The workflow refuses to start if any of the four secrets is missing, and tells
you which. It deletes the decoded key from the runner before it finishes, even
if an earlier step failed.

> **Publishing a release is public and hard to undo.** Nothing in this
> repository publishes anything on its own: a release needs either a version
> tag you pushed or a button you pressed.

### Google Play

Play needs the `.aab` bundle, which the release workflow also produces. Play's
current requirement is that **new apps target Android 16 (API level 36) or
higher**, in force since 31 August 2026 (checked 2026-11-27 at
`developer.android.com/google/play/requirements/target-sdk`). This app targets
**API 36**, which meets it.

API 37 was tried first. On 2026-11-27 sdkmanager listed `platforms;android-37`
as available and then refused to install it, which means it is not in the
stable channel yet. Once it is, raising `compileSdk` and `targetSdk` in
`gradle/libs.versions.toml` is the only change needed — AGP 9.5 already
supports API 37.

Play also runs its own signing scheme. Follow the Play Console's instructions
when you first upload; your key above becomes the upload key.

## 7. Backing up your records

**There is no cloud copy. This is the backup.**

The records live in one database file in the app's private storage. Nothing
copies it anywhere. A cloud backup is deliberately switched off, so a Google
account backup does **not** contain your earnings.

So: **Setup → Your data → Export**, regularly. Pick somewhere that is itself
backed up — a Drive folder, a Dropbox folder, an SD card you keep. A weekly
export takes ten seconds and is the difference between a lost phone costing you
a phone and costing you a year of records.

Setting up a new phone directly from the old one **does** bring the records
across, because device-to-device transfer is allowed. A phone that is simply
lost or broken does not.

## 8. What the export contains

One `.xlsx` file, ten sheets, opening in Excel, Google Sheets, LibreOffice and
Numbers:

| Sheet | Contents |
| --- | --- |
| **Trips** | Every offer and trip, 37 columns: everything you recorded and everything the app worked out. |
| **Fuel** | Every receipt, plus the economy measured across each one. |
| **Shifts** | One row per shift with its totals. |
| **Daily**, **Weekly**, **Monthly** | Totals per period. |
| **By service** | Which platform actually pays. |
| **Operating costs** | The cost rules that were in force. |
| **Vehicles** | Each vehicle and its measured economy. |
| **How numbers were worked out** | Plain-words explanations of every figure in the file. |

Money is written as real numbers with a currency format, dates as real dates,
percentages as real percentages — so you can sort, filter and build your own
formulas on top. Each primary timestamp also appears as an exact ISO-8601 UTC
string, so nothing is lost to time-zone guessing.

Exports are **byte-reproducible**: the same records always produce an identical
file. Two exports that differ mean your records changed.

## 9. Running the checks

```bash
./gradlew :core:test                      # the money arithmetic. 201 tests.
./gradlew :core:exportDemo                # regenerate the sample spreadsheet
python3 -m pip install openpyxl
python3 tools/verify_export.py samples/contract-driver-ledger-sample-export.xlsx
./gradlew :app:testDebugUnitTest          # app unit tests (needs the SDK)
./gradlew :app:lintDebug                  # static analysis (needs the SDK)
./gradlew :app:connectedDebugAndroidTest  # needs a plugged-in phone or emulator
```

The instrumented tests (`connectedDebugAndroidTest`) need a real device or
emulator and are not run in CI, because an emulator in CI is slow and flaky.
Run them on your phone before a release.

---

## Troubleshooting

### "SDK location not found"

The build cannot find your Android SDK. Go back to step 3. To check whether the
build can see it:

```bash
./gradlew :core:test
```

If the output includes *"no Android SDK found, so the :app module is
skipped"*, the SDK is not being found. If it does not include that line, it is.

### CI: "Failed to find package 'tools'"

Happened on the very first CI run, 2026-11-27. The cause was
`android-actions/setup-android`, not this project: the action asks sdkmanager
for the legacy `tools` package, which Google has removed from the SDK
repository, so it exits 1 before Gradle ever starts and every later step is
skipped.

Fixed by dropping that action. GitHub's ubuntu runners already ship the
Android SDK, so `tools/ci-prepare-android-sdk.sh` finds the SDK that is
already there, accepts the licences and installs just the platform named in
`gradle/libs.versions.toml`. If you see this error again, something has
re-added the action.

### CI: "Could not install platforms;android-NN"

Happened on CI run 3, 2026-11-27, with API 37. The catch is that sdkmanager
**listed** `platforms;android-37` as available and then refused to install it
— `--list` includes preview-channel packages, so a platform appearing there
is not proof it can be installed.

Fixed by dropping to API 36, which installs and which is Google Play's floor
for new apps anyway. If you hit this again, the script now prints the full
`--list` line for the platform and the platforms actually installed on the
machine, which is enough to tell a preview package from a missing one.

### "NoClassDefFoundError: com/android/build/gradle/api/BaseVariant"

Hit on CI runs 4 and 5, 2026-11-27, and the reason this project does **not**
use AGP 9's built-in Kotlin.

```
Failed to apply plugin 'com.android.internal.application'
 -> Could not create an instance of KotlinAndroidTarget
    at BuiltInKotlinServices.initBuiltInKotlinSupport
 -> NoClassDefFoundError: com/android/build/gradle/api/BaseVariant
```

AGP 9's built-in Kotlin asks the Kotlin plugin for a `KotlinAndroidTarget`.
Gradle then decorates that class, walking all its methods, and one of them
mentions `BaseVariant` — part of AGP's legacy variant API, which AGP 9
removed.

Raising the Kotlin version does not help. Unzipping the published plugin jars
shows `KotlinAndroidTarget` still referencing `BaseVariant` eight times in
both Kotlin 2.2.21 and 2.4.20, so no released Kotlin fixes it. Run 5 proved
it: 2.4.21 failed identically to 2.2.21.

So the project takes Google's documented way out
(`developer.android.com/build/migrate-to-built-in-kotlin`) and uses the
classic plugin, with these two flags in `gradle.properties`:

```properties
android.builtInKotlin=false
android.newDsl=false
```

Both are needed. The classic plugin is incompatible with the new DSL, and
turning the old DSL back on is what restores the legacy variant API the
plugin reaches for.

**This flag stops working in AGP 10.** Revisit when a Kotlin release ships a
`KotlinAndroidTarget` free of `BaseVariant` — check with:

```bash
unzip -p kotlin-gradle-plugin-VERSION.jar \
  org/jetbrains/kotlin/gradle/plugin/mpp/KotlinAndroidTarget.class |
  grep -c com/android/build/gradle/api/BaseVariant
```

Zero means built-in Kotlin can be turned back on: drop both flags and remove
`org.jetbrains.kotlin.android` from `app/build.gradle.kts`.

### "The 'org.jetbrains.kotlin.android' plugin is no longer required"

The opposite problem: built-in Kotlin is on while the classic plugin is also
applied. Check that both flags above are still in `gradle.properties`.

### "Cannot add extension with name 'kotlin'"

The same problem as above, with a different message. Same fix.

### A Kotlin or KSP version error

This project pins Kotlin **2.4.21** with KSP **2.3.14**.

KSP used to name the Kotlin version it was built for (`2.2.21-2.0.5`), but
from 2.3.0 it decoupled and dropped the prefix, so you can no longer read the
pairing off the version string. The two above were checked together directly.

Do **not** drop Kotlin to 2.2.x. AGP 9.5's built-in Kotlin crashes with it:

```
Failed to apply plugin 'com.android.internal.application'
 -> Could not create an instance of KotlinAndroidTarget
 -> NoClassDefFoundError: com/android/build/gradle/api/BaseVariant
```

KGP 2.2.x still references `BaseVariant`, which AGP 9 removed. Google's docs
name KGP 2.2.10 as the minimum for AGP 9.0–9.5, but AGP 9.6 defaults to KGP
2.4.20, and that is the version line that actually works. Opting out of
built-in Kotlin does not help, because the classic `kotlin-android` plugin
comes from the same KGP that is missing the class.

### "Received status code 429 from server" during a download

Maven Central is rate-limiting you. It is temporary. Wait a minute and run the
command again; Gradle keeps what it already downloaded.

### "Received status code 403" or a connection refused on `dl.google.com`

Your network is blocking Google's Maven repository. The `:core` tests still
work (`./gradlew :core:test -Pandroid=false`), but the Android app cannot be
built until that host is reachable. This is exactly the situation the
repository was written in.

### Gradle runs out of memory

Lower the heap in `gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx1g -XX:MaxMetaspaceSize=384m
```

### "INSTALL_FAILED_UPDATE_INCOMPATIBLE"

A version of the app signed with a different key is already installed —
typically a debug build when you are installing a release build, or the other
way round. Uninstall it first:

```bash
adb uninstall com.driverledger
adb uninstall com.driverledger.debug
```

The debug build deliberately uses the id `com.driverledger.debug`, so a debug
and a release copy can live on the phone at once.

### "App not installed" when tapping the file on the phone

Either the app is unsigned (see step 6), or a copy signed with a different key
is already installed (see above).

### Android lint fails the build

`abortOnError` is on, so lint problems stop the build on purpose. Read the
report it points at:

```
app/build/reports/lint-results-debug.html
```

### Something in the app module does not compile

Expected on a first run — see the status section at the top of this page.
`./gradlew :core:test` keeps passing regardless, so you can always tell whether
you have broken the arithmetic or just the Android wiring. Fix the compile
error; the calculations underneath are tested and are not the problem.

### The sample export check fails in CI

The committed sample export no longer matches what the code produces, which
means a calculation changed. If that was intended:

```bash
./gradlew :core:exportDemo
git add samples/contract-driver-ledger-sample-export.xlsx
```

If it was not intended, you have found a real regression.
