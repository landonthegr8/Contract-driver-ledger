# Setting it up, start to finish

Written for someone who has not built an Android app before. Every command is
one you can copy. If a step fails, the troubleshooting section at the end lists
the failures that actually happen and what to do about each.

---

## Honest status first: what has and has not been built

This matters more than anything else on this page, so it is at the top.

Last updated 29 Nov 2026, after CI run 32.

| Part | Status |
| --- | --- |
| The calculation core (`core/`) — all money, mileage, profit and spreadsheet code | **Built and tested.** 252 tests, all passing, on Kotlin 2.4.21 and Gradle 8.14.8. |
| The exported spreadsheet | **Produced and verified**, including being read back by openpyxl, an unrelated library. |
| The Android app (`app/`) — screens, database, export plumbing | **Built, and its unit tests pass**, on every push, in GitHub Actions. |
| An installable `.apk` | **Produced and published** for sideloading, by the "Build for my phone" workflow. See section 0. |
| The database migrations | **Exercised against real SQLite files** in `app/src/test/.../MigrationTest.kt`, from every version the app has written. |
| Anything needing a device or emulator | **Never run.** See below. |

This section used to say the Android half had never been compiled. That was true
until 28 Nov 2026 and is not true now: the `app/` module is assembled, its unit
tests are run under Robolectric, and Android lint is run, on every push. The
APK is published to a prerelease by the "Build for my phone" workflow, where a
phone's own browser can install it directly.

**What is still unverified, and it is a real gap.** Everything in
`app/src/androidTest/` needs a device or an emulator, and CI has neither. So the
instrumented tests have never run. Nor has any screen ever been *looked at*:
the layouts, the touch targets, the dialogs and the back behaviour are all
compiled and lint-clean, which is a weaker claim than working. GPS measurement
in particular can only be judged by driving with it.

Two things were built specially to narrow the gap that remains:

- `core/src/test/kotlin/com/driverledger/core/AppFacingApiTest.kt` calls every
  single `core` function, property and overload the app module uses, with the
  same argument types, so the boundary between the two modules is checked by
  the module that can be tested anywhere.
- `app/src/test/kotlin/com/driverledger/MigrationTest.kt` reconstructs each
  earlier database version on disk and lets Room migrate it, so an upgrade is
  tested without a device — which matters more than anything else here, because
  a bad migration is the one fault that destroys records rather than merely
  misreporting them.

---


### Room writes `app/schemas` only when the database changed

`exportSchema = true` and `room.schemaLocation` are both set, and most builds
still produce no `app/schemas` directory at all. That is not a misconfiguration.
KSP writes the schema JSON when it actually processes the database class, and
Gradle skips the KSP task when nothing it depends on has moved — so a build that
did not touch the database writes nothing. CI run 30, which changed no entities,
produced none; run 32, which moved to schema 3, produced the file.

A CI step that *failed* when the directory was absent therefore failed on
perfectly good builds. It now reports instead.

Nothing in this project depends on the exported JSON. `MigrationTest` does not
use `MigrationTestHelper`, so it needs no schema for version 1 — which is
fortunate, because that file was never committed and version 1 is gone. Instead
it asks Room to create the current schema, deletes each later version's own
additions from Room's generated DDL, winds `user_version` back, and lets Room
migrate. That also lets it migrate across several versions in one go, which
`MigrationTestHelper` does not do for you.

If you want the JSON — to read the shape, or to diff a change — it is printed in
the "The exported database schema" step and uploaded in the `android-reports`
artifact of any run whose build touched the database.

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
| Android SDK | platform 36, build-tools 35 | comes with Android Studio |

You do **not** need to install Gradle. The repository carries a wrapper
(`./gradlew`) which downloads the exact right version — 8.14.8 — the first time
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
as available and then refused to install it, so it is not in the stable
channel yet. AGP 8.13 tops out at API 36.1 in any case, so 36 is both the
requirement and the ceiling here.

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
./gradlew :core:test                      # the money arithmetic. 252 tests.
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

### Why this project is on AGP 8, not AGP 9

Six CI runs went into Android Gradle Plugin 9.5.1 and it never compiled a
line of app code. Recorded here so nobody tries it again unaware.

**Built-in Kotlin cannot work.** AGP 9 compiles Kotlin itself and asks the
Kotlin plugin for a `KotlinAndroidTarget`. Gradle then decorates that class,
walks its methods, and dies:

```
Failed to apply plugin 'com.android.internal.application'
 -> Could not create an instance of KotlinAndroidTarget
 -> NoClassDefFoundError: com/android/build/gradle/api/BaseVariant
```

`BaseVariant` is part of AGP's legacy variant API, which AGP 9 removed.
Raising Kotlin does not help: unzipping the published plugin jars shows
`KotlinAndroidTarget` still referencing it eight times in Kotlin 2.2.21 and
2.4.20 alike.

```bash
unzip -p kotlin-gradle-plugin-VERSION.jar \
  org/jetbrains/kotlin/gradle/plugin/mpp/KotlinAndroidTarget.class |
  grep -c com/android/build/gradle/api/BaseVariant
```

**And the documented opt-out fails differently.** Setting
`android.builtInKotlin=false` with `android.newDsl=false` and re-adding the
classic plugin clears that crash and hits another: AGP 9 puts the Kotlin
plugin on the classpath itself, so asking for `kotlin-android` *with* a
version is refused — *"already on the classpath with an unknown version, so
compatibility cannot be checked"*.

On AGP 8 none of this exists. The classic `kotlin-android` plugin, applied per
module with its own version, is simply the supported path — which is why the
overwhelming majority of Android projects look like this one. Nothing is given
up: API 36 is what Google Play requires, and the JDK is 17 either way.

If you want to try AGP 9 again later, that `grep -c` is the gate. Zero means
built-in Kotlin is finally usable.

### The build warns that "the Kotlin Gradle plugin was loaded multiple times"

Every build prints this, and it ends with advice that will break the build:

```
The Kotlin Gradle plugin was loaded multiple times in different subprojects...
Please add the Kotlin plugin to the common parent project or the root project,
then remove the versions in the subprojects.
```

**Do not follow it here.** Declaring Kotlin in the root build file is exactly
what caused the failure in the next section: the root's classloader is a parent
of each module's, so Kotlin would land in the parent while the Android plugin
stays in :app's child loader, and a parent cannot see a child's classes. That
cost a CI run to diagnose.

This project instead declares every plugin version in `pluginManagement` in
`settings.gradle.kts` and requests them by id, with no version, in each module.
Kotlin and AGP then resolve into the same loader. The warning is the price of
that arrangement and is safe to ignore.

### "ClassNotFoundException: com.android.build.gradle.BaseExtension"

Hit on CI run 8, and the least obvious failure of the lot.

Kotlin's Android support reaches into the Android Gradle plugin's own
classes: `BaseExtension` is referenced 46 times in Kotlin 2.3.21, 44 times in
2.4.21 and once in KSP 2.3.14. So the Kotlin plugin and the Android plugin
must be loaded by the **same** classloader.

A plugin declared in the root `build.gradle.kts` is loaded by the root's
classloader, which is a *parent* of every module's. The Android plugin can
only be declared in `:app`. Declare Kotlin in the root and Android in `:app`
and they end up in parent and child — and the parent cannot see the child's
classes. Hence the error.

That is why every plugin version lives in `settings.gradle.kts`, under
`pluginManagement`, and the modules ask for plugins by id with no version.
Then each plugin is resolved for whichever module asks, so they share a
loader — and nothing is resolved at all until a module asks, which is what
lets `:core:test` run with no Android SDK.

If you see this error, something has moved a plugin declaration into a
`plugins { ... }` block in the root build file. Move it back.

### "Script compilation errors" in `app/build.gradle.kts`

The build file itself is Kotlin, compiled by Gradle before any app code is
touched, and two things about it are easy to get wrong. CI run 9 hit both at
once.

**`Unresolved reference: util`** on a line using `java.util.Properties()`.
Inside a build script, `java` is not the Java package root — it is the Java
plugin's extension object, so `java.util.anything` cannot resolve. Import the
class at the top of the file instead:

```kotlin
import java.util.Properties
```

Imports are allowed above the `plugins { ... }` block. A *settings* script has
no such extension, so the fully qualified form does work there; that is why
`settings.gradle.kts` can still write `java.util.Properties()`.

**A deprecation message reported as an error**, for example
`'resourceConfigurations: MutableSet<String>' is deprecated`. Parts of the AGP
DSL are deprecated at error level, which stops the script compiling rather
than printing a warning. Either move to the replacement the message names, or
delete the line if it was an optimisation you can live without. Do not assume
the replacement DSL exists in this AGP version without checking it in a real
build.

### "requires ... compile against version 37 or later of the Android APIs"

A long numbered list of complaints, one or two per dependency, ending the
build at a task called `checkDebugAarMetadata`. It means the dependency
versions and the Android Gradle plugin disagree about how new the SDK is.

An Android library records the `compileSdk` and AGP version it demands of
whatever uses it inside its own `.aar` file, in
`META-INF/com/android/build/gradle/aar-metadata.properties`. That is the only
place it is written down: not the POM, not Maven metadata, usually not even the
release notes. So the only way to see the whole picture is to look.

The Android CI job does that for you. When the build fails it prints a step
called **"What each dependency demands (only on failure)"**, listing every
dependency with its `minCompileSdk` and `minAgpVersion`. Open the failed run in
the Actions tab, expand that step, and pick dependency versions whose
`minCompileSdk` is not above this project's `compileSdk` in
`gradle/libs.versions.toml`.

Two things make this trap easy to fall into:

* **Newest is not safest.** The newest Compose BOM wants `compileSdk` 37.1 and
  AGP 9.1, neither of which this project can use. See the note at the top of
  `gradle/libs.versions.toml` for why, and for which versions were chosen.
* **A pinned version can still be overruled.** Gradle resolves a conflict by
  taking the *highest* version anyone asks for, so a library that depends on a
  newer `androidx.core` than the one pinned here wins. The version in the
  catalogue is a floor, not a ceiling.

### Robolectric: "UnsupportedOperationException at DefaultSdkProvider"

The app's unit tests fail before any assertion runs, with a class-level
failure and this and nothing else:

```
PermissionPolicyTest > classMethod FAILED
    java.lang.UnsupportedOperationException at DefaultSdkProvider.java:170
```

It means Robolectric was asked for an Android version whose image needs a
newer **Java** than the build is running. The message says neither which SDK
nor which Java, which is what makes it expensive.

Each of Robolectric's Android images records the Java version it needs, and
you can read the list out of the library itself rather than searching for it:

```bash
# from ~/.gradle/caches, or download the jar from Maven Central
unzip -o robolectric-4.16.jar 'org/robolectric/plugins/DefaultSdkProvider*'
javap -p -c org/robolectric/plugins/DefaultSdkProvider.class | grep -A7 'bipush        36'
```

For Robolectric 4.16 that prints API 34 and 35 requiring Java **17** and API
36 requiring Java **21**. This project builds on JDK 17, because that is what
AGP 8.13 requires, so `app/src/test/resources/robolectric.properties` pins
Robolectric to `sdk=35`. The tests involved assert manifest-level facts that
did not change between those levels.

If the project ever moves to JDK 21, that pin can be raised to 36 and the file
deleted.

### A Kotlin or KSP version error

This project pins Kotlin **2.4.21** with KSP **2.3.14**.

KSP used to name the Kotlin version it was built for (`2.2.21-2.0.5`), but
from 2.3.0 it decoupled and dropped the prefix, so the version string no
longer tells you the pairing. The POM does: KSP 2.3.14's
`symbol-processing-api` depends on `kotlin-stdlib` **2.4.0**, which is how
this pair was chosen rather than guessed. To check any other pair:

```bash
curl -s "https://repo.maven.apache.org/maven2/com/google/devtools/ksp/symbol-processing-api/VERSION/symbol-processing-api-VERSION.pom" |
  grep -A2 kotlin-stdlib
```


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

### Lint does not analyze the :core module

Every lint run prints this:

```
Warning: Lint will treat :core as an external dependency and not analyze it.
 * Recommended Action: Apply the 'com.android.lint' plugin to java library
   project :core. to enable lint to analyze those sources.
```

It is accurate. `:core` is a plain Kotlin library with no Android plugin, so
Android lint skips it. That is a deliberate trade and worth knowing about: the
module holding every money and mileage calculation is covered by its own 201
unit tests rather than by lint, which is the stronger of the two for
arithmetic. If you want lint over it as well, applying `com.android.lint` to
`:core` is the documented way, and it would not change what the module
depends on.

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
