# Opaltype

- Build with JDK 17, Android SDK 36, and `./gradlew :app:assembleDebug :app:lintDebug`. Run `scripts/test-engine.sh` for standalone engine tests.
- Keep editor edits on the IME main thread. Load language data, search dictionaries and media, and transfer files off the main thread.
- Typing stays local. In protected fields suppress personalized learning and tools that might retain or disclose content.
- Test text, password and rich-content editors with the real IME. Use fictional input in committed captures.
- Original work uses the Unlicense. Preserve each upstream data and code licence.
- Keep the setup app and IME neutral in Light and Dark. Preserve clear card edges. Keep visual research and comparison media under the ignored `work/references/` directory. Publish original Opaltype screenshots with fictional input and preserve third-party notices. Use Android gesture navigation for device and emulator checks. Check both portrait and landscape for geometry changes.
- Package the committed tree with `scripts/package-release.sh` (which reads `~/.config/opaltype/release.env` when present, or `scripts/package-release.sh KEYSTORE KEY_ALIAS`). Keep signing keys, passphrases, and provider credentials outside the repository. When asked for a release or release template, bump the version if needed, commit and push, run `scripts/package-release.sh` to generate `build/releases/Opaltype-<version>/`, and provide both the artifact paths and the release template. Publish releases on `master` with tag `v<version>`, title `Opaltype <version>`, `Opaltype-<version>.apk`, `Opaltype-<version>-source.tar.gz`, and `SHA256SUMS` (single APK, non-prerelease for Obtainium, release title and notes as tag message).
