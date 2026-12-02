# Shelly

**An Android SSH workspace for your servers.** Open a shell, step away to browse files or look up a key, then return to the same session from **Connections → Open sessions**.

[Download signed APK (0.4.1)](https://github.com/nullstacks/shelly/releases/download/v0.4.1/Shelly-0.4.1-release.apk) · [Latest release](https://github.com/nullstacks/shelly/releases/latest) · Android 8.0+

## Screenshots

| Connections | Library |
| --- | --- |
| <img src="docs/screenshots/connections.png" width="320" alt="Shelly Connections screen with Quick connect and an active SSH session"> | <img src="docs/screenshots/library.png" width="320" alt="Shelly Library screen with counts for saved hosts, keys, snippets, and trusted fingerprints"> |
| **Terminal** | **SFTP** |
| <img src="docs/screenshots/terminal.png" width="320" alt="Shelly SSH terminal using Catppuccin Mocha with shell output and shortcut keys"> | <img src="docs/screenshots/sftp.png" width="320" alt="Shelly SFTP browser with distinct icons for directories, archives, scripts, images, documents, and spreadsheets"> |
| **Snippets** | **Terminal appearance** |
| <img src="docs/screenshots/snippets.png" width="320" alt="Saved shell commands with copy buttons in the Snippets screen"> | <img src="docs/screenshots/appearance.png" width="320" alt="Terminal theme and font settings with a live preview and selectable color schemes"> |

## What you can do

- **Connect over SSH** with a password or private key. Configure jump hosts, keepalives, startup commands, and agent forwarding per host.
- **Switch between live shells** with terminal tabs. The compact header matches the shortcut bar. Back leaves the shell running, and **Terminal actions → Close session** disconnects it. Fully stopping Shelly disconnects all sessions.
- **Use terminal shortcuts** for Tab, Ctrl, and the arrow keys. Open **More keys** for Esc, Alt, Home, End, Page Up, and Page Down. In **Terminal actions**, you can hide the shortcut row or preview multiline clipboard text before pasting.
- **Work with remote files** using SFTP to browse folders, search the current folder, and sort by name or size. Create folders and upload or download through the Android file picker.
- **Manage SSH keys and trust** by generating Ed25519 keys, importing existing keys, copying public keys, and reviewing trusted server fingerprints.
- **Reuse commands** with saved snippets you can copy from the Library or find and run through **Terminal actions → Run a snippet**.
- **Customize the terminal** in **Settings → Terminal appearance** with 18 color schemes, adjustable text size, and four bundled fonts that work offline. Choose Source Code Pro, JetBrains Mono, Fira Code, Cascadia Code, or Android’s system monospace.

## Install and connect

1. Download the signed release APK from [GitHub Releases](https://github.com/nullstacks/shelly/releases/latest) and open it on Android.
2. In **Connections**, select **New host** or enter a destination such as `ssh user@server.example -p 22` in **Quick connect**.
3. Enter credentials and compare the server fingerprint with one you obtained from your server administrator before trusting it.

Existing public releases can be upgraded in place. An installed debug build uses a different signing key and requires a clean install. Uninstalling it clears the app’s saved data.

## Data and security

Shelly connects directly to the servers you configure. Host profiles, trusted fingerprints, and preferences are stored locally. Passwords, private keys, passphrases, and snippets are encrypted with a key backed by Android Keystore. You can enable device authentication for app unlock and keep strict host-key checking enabled to reject changed server fingerprints.

## Build from source

Use JDK 17 and Android SDK Platform 35. Open the repository in Android Studio or run the Gradle wrapper from the project root.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Build a debug APK | `./gradlew :app:assembleDebug` | `.\gradlew.bat :app:assembleDebug` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.\gradlew.bat :app:assembleRelease` |
| Run lint | `./gradlew :app:lintDebug` | `.\gradlew.bat :app:lintDebug` |

APK builds are written to `app/build/outputs/apk/`. Sign the release APK with your Android release key before distribution.

Shelly uses Kotlin and Jetpack Compose for the Android UI, JSch for SSH and SFTP, and xterm.js for terminal rendering.

Bundled font and color scheme notices are included with the [terminal assets](app/src/main/assets/terminal/).
