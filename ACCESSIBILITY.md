# Accessibility

Shelly should be usable by as many people as possible. It has not been formally audited, and no conformance level is claimed.

## What we aim for

- Labels for icons and controls, so TalkBack can describe them.
- Touch targets of at least 48 dp for main controls.
- Layouts that adapt to large text and narrow screens.
- Readable contrast in Light, Dim and Dark.
- Motion that can be turned off in **Settings → Animations**. Android's animation setting is respected too.
- A **Reduce transparency** setting, adjustable terminal text size and a choice of terminal color schemes.

## Supported environments

Android 8.0 and later, on phones and tablets.

## Known limitations

- The terminal is drawn in a web view. Screen reader support for live output is limited and not fully tested.
- Some terminal color schemes and custom backgrounds have lower contrast. Lower the background intensity or choose another scheme if text is hard to read.
- Shelly is available in English only.

## Reporting a barrier

Open an [accessibility report](https://github.com/nullstacks/shelly/issues/new?template=accessibility.yml). Include your device, Android version, assistive technology and what you were trying to do.
