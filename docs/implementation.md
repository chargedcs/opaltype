# Opaltype implementation

Build an Android system keyboard optimized for responsive touch and comfortable glass styling. Original typography, key geometry, icons and materials. Keep the letter grid familiar and put extra tools in a collapsible rail. Use Android views for accessibility and input handling, and standard Android IME APIs for editing. Keep network and wider language searches off the UI thread.

1. Build and test the IME with tap input, editor actions, shift, accents, symbols, key repeat, spacebar cursor control, haptics, dark mode and one-handed layouts.
2. Add indexed Canadian English and French suggestions, weighted multi-edit corrections, cursor-in-word inspection, local learned-word tracking and management, local text replacements and glide recognition. Test language differences, left/right boundaries, repeated letters, accelerated word deletion and glide-word deletion. Add ranked Bangla composing candidates with a Latin fallback.
3. Add an internal search buffer to share between keyboard panels while leaving the host editor alone. Implement emoji with recents, clipboard, and FreeDict lookup using licensed packaged data.
4. Add explicitly started Android dictation and local media imports. Use KLIPY search for optional online media, storing provider slugs for favourites. Test detached editors, sensitive fields and unsupported rich content.
5. Verify APK, permissions, IME lifecycle and UI on Android. Compare warm key and gesture timings against frame budget, cross-check appearance in light/dark, and take real screenshots. Document provider setup, data licences and release limitations before committing.

Sensitive editors disable candidate history, clipboard and online panels. Keep the primary tap path independent of disk and network. No remote service receives host text or clipboard. Media uses editor-advertised types and narrowly scoped URI grants. The public APK and source omit signing keys and provider credentials.
