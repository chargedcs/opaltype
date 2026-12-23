# Development

## Editor integration

The Android IME is the normal entry point. Editor type controls the key layout and actions. Sensitive fields disable the auxiliary panels and learning. Clipboard history is off by default, stays in memory, and skips copies made while protected input is active and clips marked sensitive by their source. Normal typing, dictionary lookup, and emoji search are local. For built-in Noto search, matching happens locally and Google’s CDN receives only asset requests. When a KLIPY key is configured, KLIPY receives a submitted query or saved content ID. Dictation uses Android’s on-device recognizer after the user taps the mic. On devices without that recognizer, it can bind the installed Offline Voice Input service if its package has no Internet permission. [Offline Voice Input manifest](https://github.com/notune/android_transcribe_app/blob/v0.2.3/app/src/main/AndroidManifest.xml)

Imported files belong to the app and are limited to GIF, PNG, WebP and JPEG, up to 18 MB and 4096 × 4096 pixels. The Android document picker supplies each selected file. The content provider grants a receiving text field read access to the selected object only. Noto favourites download into the same local shelf as uploads. KLIPY favourites retain a title and ID and retrieve media when needed. Android delivers animated images if the receiving app accepts the format.

## Dependencies and data

JDK 17 and Android SDK 36 are required to build. Normal builds use the committed data packs. To regenerate them, install Python 3 and Hunspell and use the archived inputs in [Data sources](sources/README.md). FreeDict's public metadata supplies the SHA-512 digests.

```sh
mkdir -p work/data
cp docs/sources/eng-fra-0.1.6.tar.xz work/data/eng-fra.tar.xz
cp docs/sources/fra-eng-0.4.1.tar.xz work/data/fra-eng.tar.xz
curl -fL https://freedict.org/freedict-database.json -o work/data/freedict.json
tar -xzf docs/sources/typing-data.tar.gz -C work/data
python3 scripts/build-data.py
```

The English and French keyboard lists start with regional overrides. Common words are ranked by frequency and completions are indexed. The glide decoder ranks touch paths against a local lexicon. Bangla uses 89,370 Latin spellings from the bundled Dakshina training lexicon for ranked word candidates and glide typing. A small local list keeps familiar Bangladeshi spellings such as ভালো, and the phonetic rules cover words the lexicon lacks. The Latin original stays selectable. The asset builder reads the archived upstream Bangla word list from `docs/sources/`. The keyboard offers suggestions above the keys. Cross-device clipboard and text selection handles depend on Android and the host app.

## Device checks

Use Android gesture navigation (the bottom gesture bar) for all device and emulator checks and screenshots. Confirm it is enabled before testing, including after a fresh emulator boot.

The Android smoke runner opens the packaged bilingual dictionary, Bangla lexicon and emoji data, imports a synthetic GIF, renames it, reads back its shared URI, checks that a synthetic KLIPY favourite stores a reference, and verifies a full ZIP backup export/restore round-trip (including rejecting an invalid archive without altering existing state).

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w dev.opaltype.test/dev.opaltype.Smoke
```

Enable the keyboard on an Android 13+ device or emulator. Open a normal input field, a password field, and an editor that advertises GIF or image support. Exercise language switching, candidate replacement, long-press accents, typing into the password field, emoji, dictionary in both directions, import and delete, favourite restoration, dictation, and clipboard clearing. For rendering and key latency, measure frame times after repeated typing and gliding in light and dark mode. Keep test input fictional.

Opaltype 0.1.25 passed the smoke suite on Android 13 (API 33), including live GIF and sticker transfers. With gesture navigation at 720 × 1348 and 280 dpi, plain, email, URL and password fields each had 77 px key faces at a 97 px pitch. In landscape, the regular, email and URL layouts measured 49 px at a 63 px pitch. The password header stayed blank and the editor received literal keystrokes. The Android 13 system gave the IME an 84 px navigation frame for the gesture line and system controls. The matched Android 37 emulator gave it 42 px, so the keyboard on Android 13 sits higher by the system's extra allowance. [Android navigation-frame source](https://android.googlesource.com/platform/frameworks/base/+/0a8f3dd2a8f47fee05a7cd499b42117bbae9a656/services/core/java/com/android/server/wm/DisplayPolicy.java)

### Emoji picker check

Open emoji in portrait and landscape with gesture navigation. Swipe through a category, then search for `thumbs`. Hold the thumbs-up result and slide to a skin tone. Check that the editor receives one Unicode emoji and that returning to the result shows the selected tone. Repeat by lifting on the emoji and tapping a tone in the popup. Check that an accented letter still opens its own choices.

### Number keypad check

Open fields for a whole number, decimal, signed decimal, numeric password and phone number. Use the editor's requested decimal separator. Hold the separator in a signed decimal field for the signs. In phone fields hold the asterisk for # or 0 for +. Verify that Delete works and that a requested Go or Next action still reaches the editor.

### Accent gesture check

Hold E and slide onto é or ê before lifting. Repeat by lifting on E and then tapping the alternative. Drag away from the strip and lift to cancel. Check the edge of the keyboard in both orientations, then glide across several ordinary letter keys to confirm that fast swipes still type. With Shift off, slide from Shift to a letter. Confirm it inserts one capital and the next tap is lowercase. Try lifting outside the letters to cancel, then repeat with Caps Lock on.

### Multilingual glide check

With gesture navigation active, glide through H, E, L and O for `hello`. A single pass over L should be enough. Glide through C, O, L, O, U and R for `colour`. With Canadian French active, glide E, T, E for `été`. With Bangla active, glide D, U, I for `দুই`. Check that lifting inserts a word, cancel leaves the editor alone, and Delete immediately after a completed glide removes the word.

On a disposable emulator, select Opaltype with English and glide typing enabled and run `scripts/test-touch.sh` with JDK 17, Android SDK 36 and Build Tools 36.0.0. This opens a separate test editor and injects overlapping thumb taps, an accidental slide, fast glide releases, a long-press accent and a 72-keystroke burst. The normal smoke test also verifies that Android can load the adaptive launcher icon's monochrome layer.

The decoder samples the touch path by distance and compares it with each candidate word's path across the current key centres. Nearby start and end keys remain eligible. Check glides after a brief pause on the first key, at the edge of the last key, and in prose fields that disable inline suggestions.

### Punctuation check

Glide a word and insert a period, then tap a suggestion and insert a comma. The punctuation attaches to each word. Type a space by hand and repeat to verify that the typed space stays. In English, type a quoted word, a contraction and two hyphens. In Canadian French, check the French quotation marks and their nonbreaking spaces. Repeat with Smart punctuation off and in email, URL and password fields to verify literal characters.

### One-handed layout check

In portrait, hold Space and choose Left or Right. Type a letter, switch to symbols, and tap the chevron in the opposite gutter. Confirm the keys return to full width and the editor keeps its text. Rotate while a side is selected and check that the keyboard expands in landscape and restores that side on returning to portrait. Repeat in an open tool search and in a protected field.

### Number and punctuation gesture check

Hold `123`, slide to a digit or punctuation mark, and lift to insert it and return to letters. Try a quick slide, an interrupted touch, a lift off the keys, and a tap on `123` to keep the symbols open. In a URL field, start moving before the language menu opens. A stationary hold in that field still opens the language menu. Repeat the slide in a tool search field to check the character lands in its query.

### Dictation regression check

Use a device with an on-device speech recognizer and the appropriate language models. Grant microphone access in Opaltype settings. Dictate into a plain editor, type while listening, then stop the mic. Confirm the suggestion strip keeps showing typing suggestions while the mic is active and the final transcript is inserted once alongside typed text. Repeat in GIF search and check that the draft stays in the search box and only the final transcript becomes part of the query. Switch languages or focus a password field while listening. Confirm the previous session clears the draft and the password field hides the mic.

On an ARM64 device without Android’s on-device recognizer, install the companion through **Typing → Set up offline dictation** and grant its microphone permission. The standard companion package includes the Parakeet model. The smaller F-Droid build requires an imported model. Repeat the normal-editor check without changing Android’s default voice-input service. If Android rejects background microphone access, Opaltype opens the companion’s foreground voice panel and accepts its result for the original editor. The companion returns final transcripts and uses the model and language set in its app. [Offline Voice Input setup](https://github.com/notune/android_transcribe_app#custom-speech-models)

### Clipboard regression check

Use a disposable Android profile.

1. Enable clipboard history, focus a normal editor, and copy fictional text. Open Opaltype’s clipboard and confirm the text can be inserted.
2. Clear history. Confirm the current copy stays out, then copy the same text again and confirm it appears in the open panel.
3. Copy a different fixture while a password editor is active. Return to the normal editor and confirm that copy is absent. Repeat in a normal editor with Android’s sensitive flag set on the clip.
4. Switch clipboard history off and back on. Confirm previously retained clips are gone, and a fresh normal copy can appear again.

Run the smoke command with `-e onlineMedia true` on a disposable profile without a KLIPY key to exercise live Noto GIF and WebP downloads, Android content-URI delivery, attribution and saved-byte readback. The built-in catalogue indexes 75 reactions from Google’s [Animated Noto Emoji](https://googlefonts.github.io/noto-emoji-animation/) with English and French search terms. A live emulator check also restored a starred GIF after restarting Opaltype in airplane mode.

A separate Android editor advertising GIF and WebP received and decoded both live Noto formats as animated attachments. To repeat the manual check, search for `laugh` from a rich-text editor and insert Tears of joy from each tab. Repeat in a plain-text editor. The link action should appear above the results, and selecting another result should replace that action. Tap the link and confirm that the field receives the HTTPS URL.

The optional KLIPY integration uses its published search, posts, and register-share API. Use an API key enabled for GIF and sticker search. Full-resolution files stream on demand. Submitted media search uses the provider's high content filter. [KLIPY API docs](https://docs.klipy.com/) · [API terms](https://klipy.com/support/api-terms)

## Performance and verification

A 720 × 1348 Android 37 Cuttlefish guest with 2 vCPUs and guest SwiftShader ran the signed debug build. After opening the stock Messaging editor and warming the keyboard, 80 synthetic taps produced 77 reported frames. Android `gfxinfo` reported 15 ms median and 29 ms p95. The median and p95 exclude app startup. The JVM benchmark with 48,240 English words measured about 0.21 ms p95 per two queries on the test host for the glide decoder. Run `tests/EngineBenchmark.java` with the engine classes and project root as the working directory to repeat the JVM measurements.

Typing computes prefix completions on the main thread and debounces spelling suggestions on the language worker. If a word is committed before the worker returns, the same bounded spelling check runs at commit. The word list includes attested inflections validated by Hunspell. Common unambiguous contractions receive their apostrophe even when Space follows immediately. Known spellings and words with a typed apostrophe are preserved.

The build and lint passed for debug and release. An Android keyboard check verified `porikkha` → `পরীক্ষা`, selection of the second candidate `বউ` for `boi`, and gliding `dui` → `দুই`. Cuttlefish verified typing in three languages, an English glide, composition across hide/show, and translations inserted in both directions. The smoke runner checked the bundled emoji, local GIF import and Android content-URI readback, and saved references with a fixture. Live KLIPY requests need an API key. Dictation depends on a compatible on-device recognizer.

In a separate 84-tap Cuttlefish run, `gfxinfo` reported 12 ms p95 frame time with previews on and off. The preview window increased the frame count from 169 to 337. This comparison measures rendering with synthetic taps.

On Android 13, an external test editor timed receipt of each expected text update from the timestamp of the injected key release. Three 80-key runs of `Help help …`, after ten warm-up keystrokes per run, measured 1 ms median, 5–6 ms p95 and 18 ms maximum. Each tap held the key for 60 ms before release. The measurement includes IME and editor dispatch and excludes display rendering. The emulator used two vCPUs and SwiftShader.

On a Pixel 10 Pro with gesture navigation, Opaltype 0.1.27 measured 10 ms median and 23 ms p95 from key release to editor update across 80 measured taps. Opaltype 0.1.29 passed the rapid-touch regression on the same phone. In six tools-strip transitions, Android’s frame stats reported 120 Hz intervals for 119 of 120 sampled frames.

With Character preview enabled, hold a letter without alternates and verify the enlarged glyph appears above the key in both orientations. Then hold E and select an accent. Confirm that glide, cancelled touches, password entry and switching Character preview off clear or suppress the preview without shifting the keys.

## Signing and releases

Keep reference images, private captures and personal test data in the ignored `work/` directory. Use only original Opaltype captures and icons in public screenshots and release notes. Keep third-party notices and data sources alongside the code.

Keep the release signing key outside the repository and use the same key for updates. Increment `versionCode` for each release and commit the version and source before packaging.

Set `ANDROID_HOME` to an SDK with Android 36 and Build Tools 36.0.0 installed. Run the release helper from a Unix shell with JDK 17 or later. The helper builds the latest commit in a temporary directory and prompts for the keystore password after the engine tests and release lint pass.

```sh
scripts/package-release.sh /path/to/opaltype-release.p12 opaltype
```

The versioned directory under `build/releases/` contains the aligned and verified APK, the source archive for the same commit, and `SHA256SUMS`. Attach all three to the same GitHub Release so the matching code, dictionary sources and licence notices accompany the APK. The helper prints the APK signing certificate fingerprint and writes checksums for both artifacts. GitHub Actions runs build and lint checks using the debug signing configuration.

From the release directory, run `sha256sum -c SHA256SUMS` or `shasum -a 256 -c SHA256SUMS`. Install the signed APK in a disposable Android profile and test upgrading from the previous APK signed with the same key. Switching from a debug preview with a different key requires a fresh installation.

The 0.1.24 to 0.1.25 upgrade check used a disposable signing key. Both source archives matched the commits that built the APKs. After the upgrade, Dark mode remained selected. An imported GIF and a starred Noto GIF both appeared in Favourites and decoded as animations in a receiving editor while the device was offline.

### Release format

Keep published releases minimalist and Obtainium-friendly:

- **Tag:** `v<version>` on `master` (for example `v0.1.30`, matching `versionName` in `app/build.gradle`)
- **Title:** `Opaltype <version>` (for example `Opaltype 0.1.30`)
- **Assets:** `Opaltype-<version>.apk`, `Opaltype-<version>-source.tar.gz`, and `SHA256SUMS` from `build/releases/Opaltype-<version>/` (attach only one `.apk` asset so Obtainium picks it automatically)
- **Options:** Copy the release title and notes into the tag message; leave pre-release unchecked for normal releases
- **Notes structure:**

```markdown
<Release summary> for Android 13+ (`versionCode` <N>).

### Highlights
- <Key changes or features>

### Assets
- `Opaltype-<version>.apk` — signed release APK
- `Opaltype-<version>-source.tar.gz` — matching source archive (`<short-commit>`)
- `SHA256SUMS` — SHA-256 checksums (`sha256sum -c SHA256SUMS`)
```
