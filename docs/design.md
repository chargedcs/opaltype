# Interface design

Opaltype is an independent Android keyboard. The app draws its keycaps and icons with Android views and vector resources, uses Inter Variable for text, and uses Android's emoji font for emoji. The public screenshots show Opaltype running in an Android emulator.

## Glass and layout

Android's compositor supplies cross-window blur when available. The keyboard uses a uniform neutral tint over the blur in Light and Dark, with a matching opaque fill when blur is unavailable. The setup screen draws its own backdrop and card rims with AGSL on the hardware canvas, uses a floating frosted capsule dock with perimeter edge refraction and a detached circular Search button that expands into a full settings search bar, fades scrolled content smoothly beneath the status bar, and matches the launch splash background and centred mark in both themes. Dragging or switching tabs swells the active indicator into a clear refracting magnifying lens with spring settling. Software canvases fall back to clean translucent fills. Dialogs and transient notifications use solid rounded neutral cards with capsule actions and floating capsule banners (without system launcher icon badges), positioned above the dock or keyboard to avoid overlap.

The portrait keyboard uses consistent row spacing and locks the exact same total height across normal text, email, URL, password, number pad, date-time, emoji, GIFs and stickers, clipboard, dictionary, and search modes in each orientation. On the 720 px-wide Android 37 emulator, the key faces are 77 px high with 97 px between rows. With gesture navigation on that emulator, the last row ends 103 px above the navigation line. Landscape centres the letter rows and puts emoji and dictation beside the bottom row.

In one-handed mode, the keys move toward the selected side and a chevron restores full width. Rotating to landscape temporarily restores the full layout. The active language sits in the spacebar's trailing corner. Hold Space to switch languages or slide on it to move the cursor.

## Typing and editor actions

The suggestion strip marks the word that automatic correction would commit and keeps the original spelling selectable, including when the cursor sits inside an existing word. Repeatedly ignoring an automatic correction learns that spelling locally so it is no longer replaced; learned words can be inspected or deleted in Opaltype settings. Holding Delete ramps from character deletion to whole words, and tapping Delete immediately after a glided word removes the whole word. The character preview sits above the pressed key. Holding a letter with accents opens a single rounded strip. Automatic capitalization, automatic correction, character previews and smart punctuation each have a switch in Typing settings.

Smart punctuation attaches punctuation to a selected or glided word and preserves spaces typed manually. Canadian French uses guillemets with nonbreaking spaces. Address fields, protected fields and tool searches accept literal punctuation. Android receives each editor's requested Return action through the same Return key.

The number keypad uses three columns and adds decimal, phone and editor-action controls as appropriate. Email fields place the at sign and period beside the spacebar. URL fields place period, slash and a domain shortcut on the bottom row.

## Tools and motion

Emoji, dictionary, GIFs and stickers open in place of the keys without changing the keyboard height. GIFs and stickers use an animated sliding `GIFs`, `Stickers`, and `Favourites` segmented pill beside a circular import button, a full-pill search field with a clear action, and a three-column rounded card grid with floating favourite badges and borderless captions. Saved favourites can be browsed, filtered, previewed, renamed, moved to the top, imported, and deleted in the Media settings manager. Tapping a search field shows the typing grid beneath it and replaces the action pill with a circular dismiss button. Empty states fill the fixed panel area cleanly, and results scroll with a fading lower edge. Long-pressing an animated result opens a solid rounded preview popup. Emoji places its monochrome category icons and trailing delete button beneath four rows in portrait (three in landscape), with `ABC` and microphone controls along the bottom edge, and remembers the selected skin tone for a supported emoji.

The keyboard stays visible during inline dictation. A search can show a draft as the recognizer returns partial results. Only the final transcript becomes part of the query. The on-device speech provider determines language and model availability.

Panel changes, the language picker and setup appearance transitions use short fades or slides. Android's animation setting controls whether the transitions run. See the [development guide](development.md#device-checks) for portrait and landscape test cases.
