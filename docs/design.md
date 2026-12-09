# Visual references

Opaltype uses original interface code and Inter Variable. The screenshot references below inform type scale, spacing, and material. The project ships its own iconography and emulator captures.

- The iPhone user guide's light Messages capture shows neutral glass behind pale keycaps, a three-part suggestion area and a quiet control row. Opaltype uses a cool neutral panel, smaller key rims and a flat suggestion row. [Apple light keyboard capture](https://support.apple.com/zh-sg/guide/iphone/iph6d01d862/ios)
- Six Colors' iOS 27 release capture shows a translucent dark keyboard against a photograph. Its light type, row spacing, and sparse lower controls informed the dark palette, key proportions and accessory row. The active language sits at the lower trailing corner of the spacebar. Holding the spacebar opens an Opaltype card with a checkmark beside the active language. [iOS 27 dark keyboard capture](https://sixcolors.com/post/2026/09/ios-27-review-little-things-mean-a-lot/#performance-no-anxiety)
- Glissend's light inbox has a pale blue field, low-contrast boundaries and a denser Inter headline. Its dark conversation uses a deep navy field with brighter ink and concentrated mint highlights. Opaltype's management screen uses the same Inter variable font. It refracts one shared neutral backdrop with a shallow directional edge lens and a visible card outline, while retaining Android's standard input and accessibility semantics. Setup actions and the selected appearance option use a flat white or charcoal fill with the same thin border and corner radius.
- Android's compositor supplies cross-window blur when available. The keyboard uses a uniform neutral tint over the blur in both themes, with a matching opaque fill when blur is unavailable. The settings screen renders its own in-app colour field using AGSL on the hardware canvas and uses a solid fallback on a software canvas.

## Keyboard proportions

These portrait measurements use the visible display width to compare captures across devices. Panel height and the bottom-row gap are measured to the bottom of the visible screen. The gap includes the emoji and dictation row and the system navigation region.

| Measurement | iOS 27.2.1 light | iOS 27 dark | Opaltype with gesture navigation |
| --- | ---: | ---: | ---: |
| Panel height | 82% | 82% | 82% |
| Typical letter key width × height | 8.3% × 10.6% | 8.2% × 10.5% | 8.3% × 10.7% |
| Pitch between key rows | 13.4% | 13.4% | 13.5% |
| Spacebar width | 47% | 47% | 47% |
| Bottom of key row to screen edge | 17.5% | 17.7% | 17.8% |

On the 720 px-wide Android 37 emulator with gesture navigation, the last row ends 103 px above the visible navigation line. The portrait light reference is the same iOS 27.2.1 Notes recording used for the landscape comparison. Search reveals the same key grid beneath a panel sized to its content. The Return icon stays visible in text fields and search panels. Android still receives the editor's requested action when typing in a host field. [iPhone 18 Pro recording at 1:54](https://www.youtube.com/watch?v=QY4K6IjurkE&t=114s)

Across dark and light test editors, the median portrait panel tone near the suggestion row varied by 11 levels out of 255 in both themes, down from 24 in Dark and 31 in Light. In the dark reference, the median top-row glyph height is 3.8% of display width and the 123 label is 3.3%. In the matching Opaltype capture, they are 3.9% and 3.3%.

## Suggestions and accents

Opaltype's Typing settings include **Auto-capitalization**. Turning it off leaves Shift and Caps Lock available. [Apple’s iOS 27 keyboard settings](https://support.apple.com/en-nz/guide/iphone/iph1a9cae52c/27/ios/27)

Apple's predictive-text capture informed the taller suggestion lettering. Opaltype marks the replacement that Space would commit with a neutral pill and keeps the original spelling available at the left. The pill follows the automatic correction setting. [Apple predictive text capture](https://cdsassets.apple.com/live/7WUAS350/images/ios/ios-26-iphone-17-pro-messages-predictive-text-options.png)

The iPhone guide's E-key capture shows a continuous surface with one highlighted character and lettering close to the height of the letter legends. Opaltype uses a single rounded strip with flat options and follows the finger as it moves between them. [Apple accent capture](https://ipcdn-web.apple.com/assets/v2/web/a86c8bc1-f01f-419b-ad98-c5e0aecaca27)

An iPhone 18 Pro recording on iOS 27.2.1 shows the character preview as a detached rounded key above the pressed key. The landscape preview has a wider shape and is about twice the height of its base key. The portrait preview is about one and a half times the height of its base key. Opaltype uses the corresponding proportions and keeps the keyboard panel height stable. The preview gives way to accent choices on a long hold. The upper row stays quiet in protected fields, where the platform can supply credentials independently. [Portrait press at 1:56](https://www.youtube.com/watch?v=QY4K6IjurkE&t=116s) · [Landscape press at 3:35](https://www.youtube.com/watch?v=QY4K6IjurkE&t=215s) · [Apple Password AutoFill workflow](https://developer.apple.com/documentation/security/about-the-password-autofill-workflow)

## Landscape keyboard

In a Notes recording from an iPhone 18 Pro running iOS 27.2.1, the top letter row covers about 82% of the display width. Emoji and dictation sit in the outer gutters beside the bottom row. Opaltype centres its landscape keys and suggestion bar, puts those controls beside the bottom row, and offsets the home row by half a key pitch. The landscape emulator measures 49 px-tall key faces with a 63 px row pitch at 1348 px wide. At that display width, the video reference scales to 49 px and 62 px. [iPhone 18 Pro recording at 3:32](https://www.youtube.com/watch?v=QY4K6IjurkE&t=212s) · [Device and OS version](https://trevornace.com/how-to-make-your-iphone-keyboard-bigger-and-easier-to-type/)

## Punctuation

Apple’s predictive-text guide removes the space it inserted after a suggestion when punctuation follows. Opaltype applies this to both suggestions and glided words while preserving spaces typed by hand. The Smart punctuation switch controls contextual quotes and double-hyphen conversion. Canadian French uses guillemets with nonbreaking spaces. Address fields, protected fields and keyboard searches use the literal characters. [Apple’s predictive-text guide](https://support.apple.com/en-om/guide/iphone/iphd4ea90231/ios) · [Apple’s smart punctuation guidance](https://support.apple.com/en-ca/guide/numbers-iphone/tane7f9690fb/ios)

## One-handed keyboard

An iPhone 18 Pro running iOS 27.2.1 keeps the suggestion strip full width and uses about 80% of the normal key width in one-handed mode. The keys and lower controls move toward the chosen hand. The opposite edge has a chevron that restores full width. Opaltype uses the same arrangement with a neutral, high-contrast chevron. Landscape shows the full layout, and returning to portrait restores the chosen side. [iPhone 18 Pro recording at 3:12](https://www.youtube.com/watch?v=QY4K6IjurkE&t=192s) · [Apple’s one-handed keyboard guide](https://support.apple.com/guide/iphone/type-with-the-onscreen-keyboard-iph3c50f96e/27/ios/27)

## Number keypad

Apple's keypad references show three equal columns, compact digit rows with small telephone letters, and Delete to the right of zero. Opaltype uses those proportions and leaves the decimal and delete controls on its neutral surface. The area above the keys stays clear. Android actions such as Next and Done appear below the keys when an editor requests them. [Apple's virtual keyboard reference](https://developer.apple.com/design/human-interface-guidelines/virtual-keyboards)

As percentages of display width, the digit key height, row pitch and gap from zero to the bottom of the screen are 12.3%, 14.0% and 19.0% in Apple's decimal-pad image. The gesture-navigation emulator measures 12.1%, 13.8% and 19.2% in the matching layout.

## Email and URL fields

Apple's current guide shows Space followed by `@` and `.` in email fields, and three equally wide keys for `.`, `/`, and `.com` in URL fields. Opaltype uses that order and keeps its Return icon for Android editor actions. Holding the period in either field offers domain suffixes including `.ca`. In URL fields, hold `123` to reach the same language menu as on the spacebar. Apple doesn't identify the iOS build in these illustrations. [Email illustration](https://docs-assets.developer.apple.com/published/8eaf47f81d952fb41f788062120af984/virtual-keyboard-email-address%402x.png) · [URL illustration](https://docs-assets.developer.apple.com/published/5392708380ddcbec254ffa07e1717d80/virtual-keyboard-url%402x.png)

On the 720 px gesture-navigation emulator, the normal, email, URL and password key faces have the same height of 77 px and row pitch of 97 px. The bottom row ends at the same position across those fields.

## Numbers and punctuation layer

This layer keeps the same key height and row positions as the alphabet. The second row puts punctuation such as slash, colon and semicolon above the five wider punctuation keys in the third row. Apple's current guide shows these positions without identifying the iOS build. [Apple illustration](https://docs-assets.developer.apple.com/published/916933140730b2db67f8004991c558aa/virtual-keyboard-numbers-and-punctuation%402x.png)

On the 720 px gesture-navigation emulator, the five third-row punctuation keys occupy 12.1% to 12.2% of display width each. They occupy 12.3% to 12.5% each in the Apple illustration.

## Dictation

Apple’s iOS 27 guide keeps the letter keys visible during dictation and describes automatic punctuation in supported languages. Opaltype keeps the keys and suggestion strip in place during dictation. In its search panels, recognized words appear as a draft inside the search box until the recognizer returns the final result. Normal text fields request capitalization and punctuation from Android’s recognizer when supported. If a supported offline model is missing, the mic tap requests it from Android and dictation stays idle until another tap. [Apple’s iOS 27 dictation guide](https://support.apple.com/guide/iphone/dictate-text-iph2c0651d2/27/ios/27)

## Emoji picker

Apple’s iPhone guide shows a search field above an unboxed four-row emoji grid, with category shortcuts and the switch back to letters beneath the grid. The iOS 27 guide confirms horizontal swiping and bottom category shortcuts. The guide’s illustrated capture does not identify its exact OS build. Opaltype uses Android’s emoji font and its own category symbols. Its four portrait rows are spaced 86 px apart at 720 px wide. The Apple capture scales to about 97 px at that width. Tapping search shows the full typing grid, with a single swipeable row of results once there is a query. Holding a supported emoji opens a glass strip of its skin tones. The user can slide to choose one, or lift and tap an option. Opaltype remembers the selected tone per emoji. Mixed-tone sequences remain searchable as individual emoji. [Apple’s iOS 27 emoji guide](https://support.apple.com/en-ca/guide/iphone/iph69df21ec5/27/ios/27) · [Apple’s Notes capture](https://help.apple.com/assets/69F8EBBDF3B89A4F6E0C704C/69F8EBC43862495245036393/en_US/d53f05f0516c27d9e2c6ba6f7d6f324c.png)

## Panel motion

Emoji, dictionary, GIFs and stickers open as browsing panels in place of the keys. Tapping a search field reveals the full-sized typing grid beneath it. Empty states fit the hint text. Results expand the panel upward to a scrollable limit. Done returns to the panel and keeps the current query. Returning to typing, opening the language picker, and changing the setup appearance use short fades or slides. Android's animation setting also controls these transitions.
