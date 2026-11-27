#!/usr/bin/env bash
#
# Gets the Android SDK on a CI runner ready to build this app.
#
# This exists instead of `android-actions/setup-android`, which fails on
# GitHub's current ubuntu runners: it asks sdkmanager for the legacy `tools`
# package, which Google has removed from the SDK repository, and dies with
# "Failed to find package 'tools'" before Gradle ever runs.
#
# None of that is needed. The runner image already ships the SDK and
# command-line tools; all that is missing is the specific platform this app
# compiles against. So this script finds the SDK that is already there,
# accepts the licences, and installs exactly the platform named in
# gradle/libs.versions.toml — no more.
#
# If the platform cannot be installed it prints the platforms that ARE
# available and fails loudly, because that is a real answer rather than a
# confusing Gradle error several steps later.
set -euo pipefail

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$sdk" ] || [ ! -d "$sdk" ]; then
  echo "::error::No Android SDK on this runner (ANDROID_HOME and ANDROID_SDK_ROOT are unset or missing)."
  exit 1
fi
echo "Android SDK: $sdk"

sdkmanager=$(find "$sdk/cmdline-tools" -type f -name sdkmanager 2>/dev/null | sort | tail -1)
if [ -z "$sdkmanager" ]; then
  echo "::error::No sdkmanager found under $sdk/cmdline-tools"
  exit 1
fi
echo "sdkmanager:  $sdkmanager"

# Read the versions from the one place they are declared, so this script can
# never drift from what the build actually asks for.
compile_sdk=$(grep -E '^compileSdk' gradle/libs.versions.toml | tr -dc '0-9')
build_tools=$(grep -E '^buildTools' gradle/libs.versions.toml | cut -d'"' -f2)
if [ -z "$compile_sdk" ]; then
  echo "::error::Could not read compileSdk from gradle/libs.versions.toml"
  exit 1
fi
echo "compileSdk:  $compile_sdk"
echo "buildTools:  ${build_tools:-(AGP default)}"

# Usually already accepted on the runner image; harmless if so.
yes | "$sdkmanager" --licenses >/dev/null 2>&1 || true

if ! "$sdkmanager" --install "platforms;android-$compile_sdk"; then
  echo "::error::Could not install platforms;android-$compile_sdk."
  echo "Platforms that ARE available:"
  "$sdkmanager" --list 2>/dev/null | grep -oE 'platforms;android-[0-9]+' | sort -u -V | tail -15
  echo
  echo "If API $compile_sdk is not published yet, lower compileSdk and targetSdk in"
  echo "gradle/libs.versions.toml to the newest one listed above. Google Play's"
  echo "current floor for new apps is API 36."
  exit 1
fi

# Build tools are optional: AGP installs its own default when this is absent.
if [ -n "${build_tools:-}" ]; then
  "$sdkmanager" --install "build-tools;$build_tools" || \
    echo "::warning::build-tools;$build_tools unavailable; letting AGP choose its default."
fi

echo "Installed platforms:"
ls -1 "$sdk/platforms" 2>/dev/null || echo "(none listed)"
