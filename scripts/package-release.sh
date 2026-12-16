#!/usr/bin/env sh
# SPDX-License-Identifier: Unlicense
set -eu

repo=$(cd "$(dirname "$0")/.." && pwd)
if [ -z "${JAVA_HOME:-}" ] && [ -d "$repo/work/jdk/bin" ]; then
    JAVA_HOME=$repo/work/jdk
    PATH=$JAVA_HOME/bin:$PATH
    export JAVA_HOME PATH
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -d "$repo/work/sdk" ]; then
    ANDROID_HOME=$repo/work/sdk
    export ANDROID_HOME
fi

if [ "$#" -ge 2 ]; then
    keystore=$1
    alias=$2
    shift 2
elif [ "$#" -eq 0 ]; then
    config=${OPALTYPE_RELEASE_CONFIG:-${XDG_CONFIG_HOME:-$HOME/.config}/opaltype/release.env}
    if [ -r "$config" ]; then
        set -a
        # shellcheck source=/dev/null
        . "$config"
        set +a
    fi
    if [ -z "${OPALTYPE_KEYSTORE:-}" ] || [ -z "${OPALTYPE_KEY_ALIAS:-}" ]; then
        printf '%s\n' 'Usage: scripts/package-release.sh [KEYSTORE KEY_ALIAS [GRADLE_OPTIONS...]]' >&2
        exit 2
    fi
    keystore=$OPALTYPE_KEYSTORE
    alias=$OPALTYPE_KEY_ALIAS
else
    printf '%s\n' 'Usage: scripts/package-release.sh [KEYSTORE KEY_ALIAS [GRADLE_OPTIONS...]]' >&2
    exit 2
fi
case "$keystore" in
    /*) ;;
    *) keystore=$PWD/$keystore ;;
esac
if [ ! -f "$keystore" ] || [ ! -r "$keystore" ]; then
    printf '%s\n' 'Choose a readable signing keystore.' >&2
    exit 2
fi
pass_file=${OPALTYPE_KEYSTORE_PASS_FILE:-}
case "$pass_file" in
    ''|/*) ;;
    *) pass_file=$PWD/$pass_file ;;
esac
if [ -n "$pass_file" ] && { [ ! -f "$pass_file" ] || [ ! -r "$pass_file" ]; }; then
    printf '%s\n' 'Choose a readable keystore password file.' >&2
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
if [ -n "$pass_file" ]; then
    bash "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
        --ks-pass "file:$pass_file" --key-pass "file:$pass_file" \
        --v4-signing-enabled false --out "$name.apk" aligned.apk
else
    bash "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" \
        --v4-signing-enabled false --out "$name.apk" aligned.apk
fi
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
