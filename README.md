<img src="docs/shelly-spiral-shell.svg" width="72" height="72" alt="Shelly spiral-shell logo">

# Shelly

Shelly is a Secure Shell (SSH) client for Android with a tabbed terminal, a file browser, and saved commands. Step away to browse files or check a fingerprint, then return to your live shell from **Connections → Open sessions**.

[Download the signed APK](https://github.com/nullstacks/shelly/releases/download/v0.5.2/Shelly-0.5.2-release.apk) · [Release notes](https://github.com/nullstacks/shelly/releases/tag/v0.5.2) · Android 8.0+

## Screenshots

| Connections | Terminal | File browser |
| --- | --- | --- |
| <img src="docs/screenshots/connections.png" width="240" alt="Quick connect, an open SSH session, and recent hosts"> | <img src="docs/screenshots/terminal.png" width="240" alt="Live SSH terminal with a compact host tab and shortcut keys"> | <img src="docs/screenshots/sftp.png" width="240" alt="Remote files under a compact host and folder card, with search and sort in the top bar"> |
| **File preview** | **Text editor** | **Command history** |
| <img src="docs/screenshots/preview.png" width="240" alt="A shell script previewed with line numbers, with copy, edit, and download actions"> | <img src="docs/screenshots/editor.png" width="240" alt="Editing a shell script on the server, with unsaved changes and the cursor position"> | <img src="docs/screenshots/history.png" width="240" alt="Commands run today on Dev box, newest first"> |

<details>
<summary>Library, snippets, appearance, and settings</summary>

| Library | Snippets |
| --- | --- |
| <img src="docs/screenshots/library.png" width="240" alt="Library with saved hosts, SSH keys, snippets, and known hosts"> | <img src="docs/screenshots/snippets.png" width="240" alt="Saved shell commands with copy actions"> |
| **Terminal appearance** | **Settings** |
| <img src="docs/screenshots/appearance.png" width="240" alt="Terminal font and color scheme controls with a live preview"> | <img src="docs/screenshots/settings.png" width="240" alt="Shelly settings with terminal appearance, security, and session options"> |

</details>

## Install and connect

1. Download and open the signed APK on Android. [Latest release](https://github.com/nullstacks/shelly/releases/latest)
2. In **Connections**, choose **New host** or paste an SSH command such as `ssh user@server.example -p 22` into **Quick connect**.
3. Enter your credentials and compare the displayed server fingerprint with one from your server administrator before trusting it.

The signed release installs over earlier public Shelly releases. Switching from a debug build to the public release requires uninstalling the debug build, which removes its local app data.

## What you can do

- **Connect over SSH** with passwords or keys. Set up a jump host, keepalives, a startup command, or agent forwarding per host.
- **Switch between live shells** with terminal tabs. Use **Terminal actions → Close session** to disconnect a shell.
- **Keep sessions running in the background.** Shelly shows a notification while shells stay connected after you leave the app. Tap **Disconnect all** there to end them, or turn this off in **Settings → Background sessions**. Fully stopping Shelly closes all sessions.
- **Use terminal shortcuts** for Tab, Ctrl, and the arrow keys. Open **More keys** for Esc, Alt, Home, End, Page Up, and Page Down. **Terminal actions** lets you change the text size, hide the shortcut row, and review multiline clipboard text before pasting.
- **Browse and transfer files** over SSH File Transfer Protocol (SFTP). Search the current folder, sort by name or size, hide dotfiles, and pull down to refresh. Tap a file to preview text, code, logs, or images without downloading it, and tap **Edit** to change a text file and save it straight back to the server. Open a file's menu to download, rename, copy its path, or delete it. Transfers show their progress and can be canceled.
- **Review your command history** in **Library → Command history**: every command you run, grouped by day, with search and a host filter. Copy a command, save it as a snippet, or run it again from **Terminal actions → Run from history**. Shelly reads each command from the terminal screen when you press Enter, so completions and recalled commands are recorded as the shell ran them, and input the shell hides, such as passwords, is never saved. Start a command with a space to keep it out of history, or turn recording off in **Settings → Command history**.
- **Pin and duplicate hosts.** Pinned hosts appear at the top of **Connections**. Duplicate a host to reuse its settings for a similar server.
- **Manage keys and commands** in the Library. Generate an Ed25519 key, import a private key, or install a public key on a server's `authorized_keys`, then switch the host to sign in with it. Review trusted fingerprints or save a command. Use **Terminal actions → Run a snippet** to find saved commands from the shell.
- **Customize the terminal** with 18 color schemes, adjustable text size, and four bundled fonts that work offline. Open **Settings → Terminal appearance**.

## Data and security

Shelly connects directly to the servers you configure and stores host profiles, fingerprints, and preferences on your device. It encrypts passwords, private keys, passphrases, snippets, and command history with a key backed by Android Keystore. You can require device authentication to unlock the app and enable strict host key checking to reject changed fingerprints.

## Build from source

Use JDK 17 and Android SDK Platform 35. Open the project in Android Studio or run the Gradle wrapper from the repository root.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Build a debug APK | `./gradlew :app:assembleDebug` | `.\gradlew.bat :app:assembleDebug` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.\gradlew.bat :app:assembleRelease` |
| Run lint | `./gradlew :app:lintDebug` | `.\gradlew.bat :app:lintDebug` |

Find the APKs under `app/build/outputs/apk/`. Sign the release APK with your Android release key before distributing it.

Shelly uses Jetpack Compose for its UI, JSch for SSH and SFTP, and xterm.js for the terminal. [Bundled font and color scheme notices](app/src/main/assets/terminal/)
