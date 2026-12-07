# Opaltype

- Build with JDK 17, Android SDK 36, and `./gradlew :app:assembleDebug :app:lintDebug`. Run `scripts/test-engine.sh` for standalone engine tests.
- Keep editor edits on the IME main thread. Load language data, search dictionaries and media, and transfer files off the main thread.
- Typing stays local. In protected fields suppress personalised learning and tools that might retain or disclose content.
- Test text, password and rich-content editors with the real IME. Use fictional input in committed captures.
- Original work uses the Unlicense. Preserve each upstream data and code licence.
- Keep the setup app and IME neutral in Light and Dark. Preserve clear card edges. Check how the current public iOS keyboard handles each new control, gesture or visual state before adding it. Use current captures for visual checks and record the source and version in `docs/design.md`. When an Apple guide leaves the capture version unspecified, record that. Use Glissend as the setup glass reference. Use Android gesture navigation for all device and emulator tests and screenshots. Check both portrait and landscape for geometry changes.
- Package the committed tree with `scripts/package-release.sh KEYSTORE KEY_ALIAS`. Keep signing keys outside the repository and publish the source archive with the matching APK.
