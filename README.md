<p align="center">
  <img src="docs/media/opaltype.svg" width="96" height="96" alt="Opaltype opalescent key icon">
</p>

<h1 align="center">Opaltype</h1>

<p align="center">
  <strong>A glass keyboard for Android.</strong><br>
  Type in Canadian English, Canadian French, or phonetic Bangla, then reach emoji, translations, and favourite media without leaving the conversation.
</p>

<p align="center">
  <a href="#features">Features</a> ·
  <a href="#use-the-keyboard">Use the keyboard</a> ·
  <a href="#performance">Performance</a> ·
  <a href="#build">Build</a> ·
  <a href="docs/development.md">Development</a> ·
  <a href="#licence">Licence</a>
</p>

<p align="center">
  <img src="docs/media/keyboard-light.png" width="43%" alt="Opaltype in Light with the EN badge on the spacebar and the Android gesture bar">
  <img src="docs/media/keyboard-dark.png" width="43%" alt="Opaltype in Dark with the EN badge on the spacebar and the Android gesture bar">
</p>

<p align="center"><sub>Opaltype running on an Android emulator with fictional input.</sub></p>

## Features

- **Setup and backup.** Navigate `Keyboard`, `Typing`, `Words`, and `Media` with the floating frosted dock, or tap the detached Search button to filter and toggle settings directly. Export and restore a complete local ZIP backup containing preferences, appearance, API key, text replacements, learned words, and saved favourite media files.
- **Appearance.** Follow the system or pick Light or Dark with the animated segmented selector. The setup screen refracts its own backdrop around the cards and dock.
- **Typing.** Tap or glide. Slide from Shift to a letter for a single capital. Slide from `123` for one number or symbol. Auto-capitalization, automatic correction, character preview, and smart punctuation can be turned off in Typing settings. Hold a key and slide to an accent or symbol, or lift and tap your choice. Slide across the spacebar to move the cursor. Includes optional haptics, clicks, local shortcuts, one-handed positioning, and light/dark themes.
- **Canadian English and French.** Local suggestions use Canadian English spellings and French vocabulary with a Canadian overlay. Hold the spacebar to switch between languages.
- **Phonetic Bangla.** Type `porikkha` to compose `পরীক্ষা`, or glide in Bangla mode. Tap an alternative spelling or press space to accept the first candidate.
- **Dictionary.** Look up a word in English or French and tap a translation to insert it. FreeDict data ships with the app for offline use.
- **Emoji and clipboard.** Swipe through Unicode emoji, jump to a category, or search. The picker keeps recent selections and stays open for multiple emoji. Hold an emoji with skin tones, then slide to choose one. Optional clipboard history keeps up to 20 snippets in memory. It skips clips marked sensitive and clips copied while a protected field is active.
- **GIFs and stickers.** Search built-in Noto reactions in English or French with no API key. Imports and favourited Noto reactions work offline. Browse, preview, rename, reorder, import, and delete saved favourites in **Media → Saved favourites**. Set a KLIPY key to search its wider catalogue. KLIPY favourites also appear locally and reload by ID when connected.
- **Dictation.** Tap the mic to start on-device speech recognition and keep typing while the mic is active. The Dictation card in Typing settings shows live microphone permission status and opens Android app settings when needed. If a supported Android model is missing, Opaltype asks for its download. On phones without a system on-device recognizer, use [Offline Voice Input](https://github.com/notune/android_transcribe_app/releases/latest) through **Typing → Set up offline dictation**. Open the companion app once, grant microphone access in both apps, and select a model if the companion package omitted one. The bundled Parakeet model supports English and French. Bangla needs a compatible multilingual model such as Whisper. Punctuation and language selection depend on the active recognizer.

## Use the keyboard

Opaltype requires Android 13 or later. See [Build](#build) to install from source and the [signing guide](docs/development.md#signing-and-releases) to prepare a release APK.

1. Open Opaltype and tap **Enable**, then turn on Opaltype in Android settings. Return to Opaltype, tap **Choose keyboard**, and select **Opaltype**.
2. Hold the spacebar to open the language picker, choose a one-handed layout, or open keyboard settings. In a one-handed layout, tap the arrow to return to full width. The corner of the spacebar shows the active language. Drag across the spacebar to move the cursor.
3. Tap **◇** above the keys for Emoji, GIF, Clipboard, or Dictionary. In Dictionary, choose the direction, tap **Look up one word**, type a word, and tap a translation to insert it.
4. Open **◇ → GIF**, slide or tap between **GIFs**, **Stickers**, and **Favourites**, and tap the search field to show the keys. Type a search and press the Return key. Hold a GIF or sticker to preview its animation, or tap to insert it. Star a result to add it to Favourites, and manage saved favourites (rename, preview, reorder, or delete) from **Media → Saved favourites**. Apps that accept the image format receive the attachment. For online results in plain text fields, tap **Insert link** above the results.

## Performance

The typing engine uses local, indexed word lists. Media search and dictionary loading happen off the UI thread. A warmed 80-tap run in an external editor took **15 ms median** and **29 ms p95** per rendered frame on an Android 37 Cuttlefish emulator with guest software rendering. These figures describe the emulator. [Measurements and verification](docs/development.md#performance-and-verification)

## Privacy

Typing, word lookup and emoji search run locally. Clipboard history is optional and kept in memory. Online media sends requests to the media provider when used. Dictation starts from the mic key and uses an on-device recognizer. [Data handling and provider details](docs/development.md#editor-integration)

## Build

Use JDK 17 or later and Android SDK 36 with Build Tools 36.0.0.

```sh
./gradlew :app:assembleDebug :app:lintDebug
scripts/test-engine.sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See the [development guide](docs/development.md) for upstream data, runtime privacy, device checks, and signing.

## Licence

Opaltype's original work uses the [Unlicense](UNLICENSE). Bundled fonts, datasets and the Gradle wrapper retain their respective licences. [Third-party notices](app/src/main/assets/licenses/NOTICE.md) · [Data sources](docs/sources/README.md)
