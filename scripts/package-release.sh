#!/usr/bin/env sh
# SPDX-License-Identifier: Unlicense
set -eu

if [ "$#" -lt 2 ]; then
    printf '%s\n' 'Usage: scripts/package-release.sh KEYSTORE KEY_ALIAS [GRADLE_OPTIONS...]' >&2
    exit 2
fi
keystore=$1
alias=$2
shift 2
case "$keystore" in
    /*) ;;
    *) keystore=$PWD/$keystore ;;
esac
if [ ! -f "$keystore" ] || [ ! -r "$keystore" ]; then
    printf '%s\n' 'Choose a readable signing keystore.' >&2
    exit 2
fi

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [ -z "$sdk" ]; then
    printf '%s\n' 'Set ANDROID_HOME to the Android SDK with Build Tools 36.0.0 installed.' >&2
    exit 2
fi
ANDROID_HOME=$(cd "$sdk" && pwd)
export ANDROID_HOME
tools=$ANDROID_HOME/build-tools/36.0.0
repo=$(cd "$(dirname "$0")/.." && pwd)
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT

git -C "$repo" archive --format=tar.gz --prefix=Opaltype/ --output="$scratch/source.tar.gz" HEAD
tar -xzf "$scratch/source.tar.gz" -C "$scratch"
cd "$scratch/Opaltype"
scripts/test-engine.sh
./gradlew :app:assembleRelease :app:lintRelease "$@"

apk=app/build/outputs/apk/release/app-release-unsigned.apk
"$tools/aapt2" dump badging "$apk" > "$scratch/badging"
version=$(sed -n "s/^package: .* versionName='\([^']*\)'.*/\1/p" "$scratch/badging")
case "$version" in
    ''|*[!0-9A-Za-z._-]*) printf '%s\n' 'Could not read a valid APK version.' >&2; exit 1 ;;
esac
name=Opaltype-$version
output=$repo/build/releases/$name
if [ -e "$output" ]; then
    printf 'Release directory already exists: %s\n' "$output" >&2
    exit 1
fi

cd "$scratch"
"$tools/zipalign" -P 16 -f 4 "$scratch/Opaltype/$apk" aligned.apk
bash "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
    --v4-signing-enabled false --out "$name.apk" aligned.apk
bash "$tools/apksigner" verify --verbose --print-certs "$name.apk"
"$tools/zipalign" -c -P 16 4 "$name.apk"
mv source.tar.gz "$name-source.tar.gz"
if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$name.apk" "$name-source.tar.gz" > SHA256SUMS
else
    shasum -a 256 "$name.apk" "$name-source.tar.gz" > SHA256SUMS
fi

mkdir -p "$repo/build/releases"
mkdir "$output"
mv "$name.apk" "$name-source.tar.gz" SHA256SUMS "$output"
printf 'Release files: %s\n' "$output"
