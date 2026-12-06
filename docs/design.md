# Visual references

Opaltype uses original interface code and Inter Variable. The screenshot references below inform type scale, spacing, and material. The project ships its own iconography and emulator captures.

- The iPhone user guide's light Messages capture shows neutral glass behind pale keycaps, a three-part suggestion area and a quiet control row. Opaltype uses a cool neutral panel, smaller key rims and a flat suggestion row. [Apple light keyboard capture](https://support.apple.com/zh-sg/guide/iphone/iph6d01d862/ios)
- Six Colors' iOS 27 release capture shows a translucent dark keyboard against a photograph. Its light type, row spacing, and sparse lower controls informed the dark palette, key proportions and accessory row. The Android navigation inset reserves separate space below the keys. [iOS 27 dark keyboard capture](https://sixcolors.com/post/2026/09/ios-27-review-little-things-mean-a-lot/#performance-no-anxiety)
- Glissend's light inbox has a pale blue field, low-contrast boundaries and a denser Inter headline. Its dark conversation uses a deep navy field with brighter ink and concentrated mint highlights. Opaltype's management screen uses the same Inter variable font. It refracts one shared neutral backdrop with a shallow directional edge lens and a visible card outline, while retaining Android's standard input and accessibility semantics.
- Android's compositor supplies cross-window blur when available. The keyboard falls back to a neutral tinted panel on devices or modes that disable it. The settings screen renders its own in-app colour field using AGSL on the hardware canvas and uses a solid fallback on a software canvas.

## Keyboard proportions

Width-normalized measurements keep the comparison independent of screenshots' pixel densities. The Apple light capture's panel occupies about 85% of the visible display width in height. The iOS 27 dark capture is about 81%. Both have letter keys around 11% of the display width in height. In the 720 px-wide Android capture, Opaltype's panel measures approximately 596 px from rim to screen bottom (83%), and the letter faces measure about 76 px (11%). The Android navigation area is included, since it follows the accessory row in the same visible panel. The measurement is a visual point of reference across apps and devices.
