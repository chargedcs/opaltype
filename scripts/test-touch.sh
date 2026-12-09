#!/usr/bin/env sh
# SPDX-License-Identifier: Unlicense
set -eu
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
test -n "$sdk" || { echo "Set ANDROID_HOME to the Android SDK." >&2; exit 1; }
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-36/android.jar"
package=dev.opaltype.touchtest
test "$(adb shell settings get secure default_input_method | tr -d '\r')" = "dev.opaltype/.OpalIme" || {
    echo "Select Opaltype on the test device before running the touch tests." >&2
    exit 1
}
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir "$scratch/classes" "$scratch/dex"
javac -encoding UTF-8 --release 17 -cp "$platform" -d "$scratch/classes" tests/TouchTest.java
jar cf "$scratch/classes.jar" -C "$scratch/classes" .
sh "$tools/d8" --min-api 33 --lib "$platform" --output "$scratch/dex" "$scratch/classes.jar"
cat > "$scratch/AndroidManifest.xml" <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="dev.opaltype.touchtest">
    <application android:label="Opaltype touch test" android:theme="@android:style/Theme.Material.Light.NoActionBar">
        <activity android:name=".TouchTest$Editor" android:exported="false"
            android:windowSoftInputMode="stateAlwaysVisible|adjustResize" />
    </application>
    <instrumentation android:name=".TouchTest" android:targetPackage="dev.opaltype.touchtest" />
</manifest>
EOF
"$tools/aapt2" link -I "$platform" --manifest "$scratch/AndroidManifest.xml" --min-sdk-version 33 \
    --target-sdk-version 33 -o "$scratch/unsigned.apk"
jar uf "$scratch/unsigned.apk" -C "$scratch/dex" classes.dex
"$tools/zipalign" -f 4 "$scratch/unsigned.apk" "$scratch/aligned.apk"
keytool -genkeypair -keystore "$scratch/test.jks" -alias fixture -storepass android -keypass android \
    -dname "CN=Opaltype Touch Test" -keyalg RSA -keysize 2048 > /dev/null 2>&1
sh "$tools/apksigner" sign --ks "$scratch/test.jks" --ks-pass pass:android \
    --out "$scratch/test.apk" "$scratch/aligned.apk"
adb install -t "$scratch/test.apk"
trap 'adb uninstall "$package" >/dev/null; rm -rf "$scratch"' EXIT
adb shell am instrument -w -r "$@" "$package/.TouchTest" > "$scratch/result"
cat "$scratch/result"
rg -q '^INSTRUMENTATION_CODE: -1' "$scratch/result"
