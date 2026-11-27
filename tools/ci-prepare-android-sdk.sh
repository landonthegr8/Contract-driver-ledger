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

if [ -d "$sdk/platforms/android-$compile_sdk" ]; then
  echo "platforms;android-$compile_sdk is already installed."
elif ! "$sdkmanager" --install "platforms;android-$compile_sdk"; then
  echo "::error::Could not install platforms;android-$compile_sdk."
  echo
  # Print the matching LINES, not just the package names. sdkmanager will
  # happily list a platform it then refuses to install, because --list shows
  # preview-channel packages too -- that is exactly what happened with
  # android-37 on 2026-11-27 -- and only the full line shows the version and
  # channel that explain why.
  echo "What sdkmanager says about this platform:"
  "$sdkmanager" --list 2>/dev/null | grep -E "platforms;android-$compile_sdk\b" || \
    echo "  (nothing at all -- the package does not exist in any channel)"
  echo
  echo "Platforms that are installed and therefore certainly usable:"
  ls -1 "$sdk/platforms" 2>/dev/null | sed 's/^/  /' || echo "  (none)"
  echo
  echo "Lower compileSdk and targetSdk in gradle/libs.versions.toml to a"
  echo "platform that installs. Google Play's floor for new apps is API 36."
  exit 1
fi

# Build tools are optional: AGP installs its own default when this is absent.
if [ -n "${build_tools:-}" ]; then
  "$sdkmanager" --install "build-tools;$build_tools" || \
    echo "::warning::build-tools;$build_tools unavailable; letting AGP choose its default."
fi

echo "Installed platforms:"
ls -1 "$sdk/platforms" 2>/dev/null || echo "(none listed)"
