# Shelly for Android · Compose redesign

This version builds on upstream revision `e409e91`. It keeps the Android application, session engine and encrypted storage. The new styling uses Android system fonts and custom rounded vectors and attributed brand marks. No Apple font or icon files are required.

See the [shared component guide](COMPONENTS.md) for picker behavior and integration.

## Try it

- Fresh installations follow the system appearance with Blue selected. Saved themes and terminal palettes are retained. Pixel styling has been retired.
- On Home, tap the plus button to add a host. Long-press a host to open its menu. Swipe toward the end of the row to pin or unpin, or toward the start to open Files. The visible menus offer the same actions.
- In Files, use View options to switch between grid and list. Each file tab remembers its layout while open. Long-press a file for actions, or use its menu.
- The dock uses a tinted surface. Settings → General → Reduce transparency makes the controls opaque.

## Preview 11 files and navigation

The preview and editor share a 48 dp toolbar that expands for larger text.

- Grid tiles adapt to screen width and font scaling. Tap the upper-right ellipsis for actions or tap the tile to open it.
- Preview and Edit use the filename to select a lightweight syntax highlighter. The gutter stays put while you scroll sideways. A wrapped line has one number. The editor highlights the active number and reports the cursor position below the text.
- Highlighting is approximate. Unrecognized files use plain text. The preview colors visible lines. At 4,096 characters or 200 line breaks, editing uses Android DynamicLayout with a viewport of syntax spans, a small overscan and a 768-span cap. Individual lines over 8,192 characters stay plain in this mode. The gutter uses logical line offsets and draws alongside the text. Editing still accepts complete UTF-8 files up to 256 KiB.
- Open [the navigation study](nav-preview/index.html) offline to compare the original and proposed dock icons. Select any tab or switch appearances. The installed dock now uses the soft duotone set. The launcher remains unchanged.

## Menus and forms

- Tap a host's ellipsis or hold its row for the same actions. Shell disconnection uses a bottom sheet on phones with a separate Cancel button. On wide screens, confirmations appear in the center.
- In New host, switch between Password and SSH key. In Settings → Terminal appearance, tap the font size to open the wheel. Scroll or tap a value and choose Done to save it. Cancel keeps the previous size.
- Android manages the keyboard, biometric prompt, file chooser, system permissions and sharing. Those screens follow the phone's system theme.

## Build and test

Install JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or configure the SDK path in Android Studio. From the project root, run the following commands.

```sh
./gradlew :app:assembleDebug
# Optimized preview for Android 8 or later
./gradlew -PshellyPreview=true :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk shelly-26.apk
# Optimized preview for Android 12 or later
./gradlew -PshellyPreview=true -PshellyModern=true :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk shelly-31.apk
mkdir -p app/build/screenshots
SHELLY_SCREENSHOTS="$PWD/app/build/screenshots" ./gradlew :app:testDebugUnitTest
```

Both optimized previews use R8, resource shrinking, version code 45 and the local debug key. The key is excluded from this archive. A local rebuild uses your own key.

Install `app/build/outputs/apk/debug/app-debug.apk` with Android Studio or `adb install -r app/build/outputs/apk/debug/app-debug.apk`. The debug package is `com.shelly.app.debug` and is separate from the upstream release. A debug installation signed with another key cannot be upgraded with this APK. Back up its data before replacing it.

The Compose UI tests use Robolectric and sample connections. For device testing, use a disposable test host. Check host verification, biometric unlock, shell reconnect, keyboard visibility and scrolling, SFTP upload and download, session preview privacy and rotation with drafts open. Exercise large text, gesture navigation and the system animation scale. Check blur and frame pacing on hardware with and without transparency enabled.

## Screenshots

These captures use sample data from Compose tests. Robolectric uses the solid dock fallback. Hardware blur requires Android 12 or later.

| Home | Sessions | Files |
| --- | --- | --- |
| <img src="connections.png" width="240" alt="Home"> | <img src="terminal-session-previews.png" width="240" alt="Sessions"> | <img src="files-single-shell-action.png" width="240" alt="Files"> |
| **Monitor** | **Settings** | **Tablet** |
| <img src="monitor-health.png" width="240" alt="Monitor"> | <img src="settings-dark.png" width="240" alt="Settings"> | <img src="tablet.png" width="240" alt="Tablet navigation"> |

See also [light Home](connections-light.png), [file grid](files-grid.png), [network history](network.png), [terminal controls](terminal-bottom.png), [Library](library-dark.png) and [Assistant](assistant-dark.png).

## Compact phone checks

| Dark Sky accent | Settings during push | Sessions confirmation |
| --- | --- | --- |
| <img src="compact-sky.png" width="228" alt="One row of accents"> | <img src="features-slide.png" width="228" alt="Mid-transition without overlap"> | <img src="session-disconnect.png" width="228" alt="Disconnect and Cancel"> |

## Shared pickers

| Host list | Jump host on a compact phone | Command history |
| --- | --- | --- |
| <img src="host-picker.png" width="228" alt="Pinned and saved hosts"> | <img src="jump-host-picker.png" width="228" alt="Optional jump host"> | <img src="command-picker.png" width="228" alt="Command history"> |

## Controls

These captures show the overlay window in isolation. On the phone, the underlying screen remains visible through the dimmed background.

| Host actions | Terminal actions | Save alert |
| --- | --- | --- |
| <img src="host-menu.png" width="228" alt="Host actions"> | <img src="terminal-actions-zoom.png" width="228" alt="Terminal controls"> | <img src="alert.png" width="228" alt="Save alert"> |

| New host | Disconnect | Text size |
| --- | --- | --- |
| <img src="host-form.png" width="228" alt="Host form"> | <img src="disconnect.png" width="228" alt="Disconnect alert"> | <img src="font-wheel.png" width="228" alt="Font wheel"> |

## Verification report

See [Preview 11 checks](VERIFICATION.md) and [device profiling instructions](../../benchmark/README.md).
