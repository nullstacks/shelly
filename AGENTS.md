# Shelly contributor notes

Shelly is a native Android app built with Kotlin and Jetpack Compose. Its visual direction draws on Apple's design language, especially grouped settings, inset cards, rounded controls, and directional navigation. Keep the app's own identity and Android interaction conventions. Use the Shelly prefix for shared UI components and their files.

Start with docs/redesign/COMPONENTS.md, ui/design, and ui/theme under the app source tree. Use theme tokens, Android system typography, accessible touch targets and the saved navigation motion setting. Check both light and dark appearances, narrow layouts, and large text.

For build and test details see README.md and docs/preview11-local.md. Keep the preview package separate from existing installs. Preserve saved hosts, credentials, and signing keys.

Use https://icons.ronykax.com/ skills to generate icons.
