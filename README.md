# Shelly

**An Android SSH workspace for your servers.** Open a shell, step away to browse files or look up a key, then return to the same session from **Connections → Open sessions**.

[Download the signed APK](https://github.com/nullstacks/shelly/releases/latest) · [Release history](https://github.com/nullstacks/shelly/releases) · Android 8.0+

## Screenshots

| Connections | Library |
| --- | --- |
| <img src="docs/screenshots/connections.png" width="320" alt="Shelly Connections screen with Quick connect and an active SSH session"> | <img src="docs/screenshots/library.png" width="320" alt="Shelly Library screen with counts for saved hosts, keys, snippets, and trusted fingerprints"> |
| **Terminal** | **SFTP** |
| <img src="docs/screenshots/terminal.png" width="320" alt="Shelly SSH terminal with shell output and a shortcut key row"> | <img src="docs/screenshots/sftp.png" width="320" alt="Shelly SFTP browser showing a remote directory and file transfer controls"> |

## What you can do

- **Connect over SSH** with a password or private key. Configure jump hosts, keepalives, startup commands, and agent forwarding per host.
- **Switch between live shells** with terminal tabs. Back returns to your previous screen and leaves the shell running. Use **×** to close a session. Fully stopping the app disconnects its sessions.
- **Work with remote files** using SFTP to browse directories, create folders, and upload or download through the Android file picker.
- **Manage SSH keys and trust** by generating Ed25519 keys, importing existing keys, copying public keys, and reviewing trusted server fingerprints.
- **Reuse commands** with saved snippets you can copy or run in a terminal. Adjust terminal colors, text size, and shortcut feedback in Settings.

## Install and connect

1. Download the signed release APK from [GitHub Releases](https://github.com/nullstacks/shelly/releases/latest) and open it on Android.
2. In **Connections**, select **New SSH host** or enter a destination such as `ssh user@server.example -p 22` in **Quick connect**.
3. Enter credentials and compare the server fingerprint with one you obtained from your server administrator before trusting it.

Existing public releases can be upgraded in place. An installed debug build uses a different signing key and requires a clean install. Uninstalling it clears the app’s saved data.

## Data and security

Shelly connects directly to the servers you configure. Host profiles, trusted fingerprints, and preferences are stored locally. Passwords, private keys, passphrases, and snippets are encrypted with a key backed by Android Keystore. You can enable device authentication for app unlock and keep strict host-key checking enabled to reject changed server fingerprints.

## Build from source

Use JDK 17 and Android SDK Platform 35. Open the repository in Android Studio or run the Gradle wrapper from the project root.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Build a debug APK | `./gradlew :app:assembleDebug` | `.gradlew.bat :app:assembleDebug` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.gradlew.bat :app:assembleRelease` |
| Run lint | `./gradlew :app:lintDebug` | `.gradlew.bat :app:lintDebug` |

APK builds are written to `app/build/outputs/apk/`. Sign the release APK with your Android release key before distribution.

Shelly uses Kotlin and Jetpack Compose for the Android UI, JSch for SSH and SFTP, and xterm.js for terminal rendering.
