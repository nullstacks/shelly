<img src="docs/shelly-spiral-shell.svg" width="72" height="72" alt="Shelly spiral-shell logo">

# Shelly

Shelly is an Android SSH client for managing servers from a phone or tablet. Keep multiple shells and files open, inspect Linux servers, and run reviewed commands across selected hosts.

**[What changed in 0.15.0](CHANGELOG.md)** · Android 8.0+ · The downloads below are earlier published builds.

[Download stable 0.5.2](https://github.com/nullstacks/shelly/releases/download/v0.5.2/Shelly-0.5.2-release.apk) · [Try 0.5.3 preview 3](https://github.com/nullstacks/shelly/releases/tag/v0.5.3-preview.3)

The optimized preview installs alongside the stable app. Each has its own hosts, keys, and settings. Keep the stable app installed to retain its data.

## Arrange terminal shortcuts

Open **More keys (•••) → Customize shortcut keys** in the terminal. You can also open the editor in **Sessions** or **Settings → Features & navigation → Shortcuts**. Hold a key and drag it to its new position, or use its menu to move it. The first keys appear first on narrow screens. Drop a key in **Available** to hide it.

**New shortcut** lets you add a Ctrl or Alt combination, a special key, single-line text or a saved snippet. Text inserts without Enter. Snippets open for review, including any variables. Key combinations take effect immediately. Tap **Save** to apply the layout to all hosts. Reset keeps custom shortcuts in Available.

| Shortcut order | Create a shortcut | Tunnel profiles |
| --- | --- | --- |
| <img src="docs/workspace/shortcut-editor.png" width="240" alt="Drag handles and terminal bar preview"> | <img src="docs/workspace/new-shortcut.png" width="240" alt="An Interrupt key for Ctrl+C"> | <img src="docs/workspace/tunnels.png" width="240" alt="Saved tunnel with port direction, state and Start button"> |

## Guided tools

In **Library → Automation**, try **Disk usage**, then **Choose targets**. Check the command and hosts before running a step. Results show each host’s output. Production hosts require an extra review. Stopping a batch may leave remote work running.

In **Library → Access & tunnels**, choose a host and save the connection options before testing SSH. Open **Tunnels** to create or start a profile. Local and SOCKS profiles listen on the phone. Remote profiles ask the SSH host to listen. Check the server policy and who can reach the service before starting. Tap the info icon on either tool for its walkthrough.

## App backgrounds

Choose **Settings → Appearance → App background** to switch between Default, Ambient mesh, Aurora glow, Dotted grid, Topographic lines and Circuit pattern. Tap a tile to apply it, use the slider to adjust its intensity, then tap the expand icon to see it full screen. The backgrounds adapt to light and dark mode. Terminal colors and file previews stay independent.

| Dark appearance | Light appearance | Aurora glow on Home |
| --- | --- | --- |
| <img src="docs/workspace/background-picker.png" width="240" alt="The six backgrounds with Ambient mesh selected"> | <img src="docs/workspace/background-picker-light.png" width="240" alt="Circuit pattern selected with intensity controls"> | <img src="docs/workspace/home-aurora.png" width="240" alt="Warm gradient around the Home heading and rounded navigation"> |

## Customize Shelly

Open **Settings → Features & navigation** to choose the tabs, tools and shortcuts you use. You can hide Monitor, Sessions and Library individually. The bar and tablet rail update immediately. Home and Settings always stay available. Hiding a feature preserves its data.

| Features | Shortcuts | Tool defaults |
| --- | --- | --- |
| <img src="docs/workspace/features.png" width="240" alt="Monitor turned off with four tabs remaining"> | <img src="docs/workspace/shortcuts.png" width="240" alt="Home and terminal shortcuts"> | <img src="docs/workspace/tool-defaults.png" width="240" alt="Paused, read-only Monitor and Automation preferences"> |

Use **Defaults** to configure Monitor, Automation and SSH tunnels. Turn a tool on in **Features** to see its defaults. Read-only Monitor removes server action menus within Monitor. Automation still requires review. Tunnel profiles keep their original type. The reset button on this page restores feature settings only.

## Monitor and terminal search

| Health | Processes | Services |
| --- | --- | --- |
| <img src="docs/workspace/monitor-health.png" width="240" alt="CPU history, memory and disk gauges"> | <img src="docs/workspace/monitor-processes.png" width="240" alt="Process usage and filters"> | <img src="docs/workspace/monitor-services.png" width="240" alt="Service status, actions and logs"> |

Choose a saved host, then open **Health**, **Processes**, **Services**, **Journal**, **Docker** or **Podman**. The clock menu sets the refresh interval. While paused, tap refresh for a single reading. Use a service or container’s **Logs** button to inspect that target. Open the row menu to review an action before confirming it.

In a terminal, choose **Find output** or search the selected text. The counter shows your position. The arrows cycle through exact matches, including matches across wrapped rows.

## Workspace preview

| Home | Library | Settings |
| --- | --- | --- |
| <img src="docs/workspace/connections.png" width="240" alt="Quick connect, shortcuts, and sample hosts with an open session"> | <img src="docs/workspace/library.png" width="240" alt="Library tiles for hosts, keys, snippets, and trusted fingerprints"> | <img src="docs/workspace/settings.png" width="240" alt="App accent selector with Mint selected"> |

| Automation | Access and tunnels | Backup and restore |
| --- | --- | --- |
| <img src="docs/workspace/automation.png" width="240" alt="Runbook editor and disk usage starter"> | <img src="docs/workspace/access.png" width="240" alt="Mosh, interactive authentication and SSH proxy options"> | <img src="docs/workspace/backup.png" width="240" alt="Passphrase and separate credential options"> |

[Tablet layout](docs/workspace/tablet.png) · Screens captured with sample data in Android UI tests.

- The rounded navigation bar shows how many shells are open. On tablets and wide windows it moves to the side. Use the folder icon beside a host to browse its files directly.
- In **Home**, paste a host address with the clipboard button, review it, then tap the arrow. The shortcuts below it open Hosts, Files, Snippets, and History. Closing a session here asks for confirmation.
- Choose **Browse files** from a host menu or from **Terminal actions** to go directly to that server in SFTP. Tap the terminal icon to open or resume that host’s shell. Tap the folder icon in the shell to return to your file.
- In **Hosts**, filter by **Pinned** or **Connected**, or search by group, tag, name, username, address, or port. When adding a host, open **Add an SSH key** or **Manage keys** and return with Back to keep the draft.
- Choose **Settings → Appearance** for System, Light or Dark. Choose a fixed app accent or use your Android wallpaper colors on Android 12 and newer. Terminal colors stay independent. See the [dark workspace](docs/workspace/welcome-dark.png) and [server metrics](docs/workspace/health-summary.png).

<details>
<summary>Screenshots from the 0.5.2 release</summary>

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
</details>

## Install and connect

1. Download the APK from the [stable release](https://github.com/nullstacks/shelly/releases/latest) or the [AI preview](https://github.com/nullstacks/shelly/releases/tag/v0.5.3-preview.3) and open it on Android.
2. In **Home**, choose **New host** or paste an SSH command such as `ssh user@server.example -p 22` into **Quick connect**.
3. Enter your credentials and compare the displayed server fingerprint with one from your server administrator before trusting it.

Stable releases use `com.shelly.app`. The preview uses `com.shelly.app.debug` and a separate debug signing certificate. It can update an earlier preview signed with the same key.

## What you can do

- **Connect over SSH** with passwords or keys. Set up a jump host, keepalives, a startup command, or agent forwarding per host.
- **Switch between live shells** with terminal tabs. Use **Terminal actions → Close session** to disconnect a shell.
- **Keep sessions running in the background.** Shelly shows a notification while shells stay connected after you leave the app. Tap **Disconnect all** there to end them, or turn this off in **Settings → Background sessions**. Fully stopping Shelly closes all sessions.
- **Use terminal shortcuts** for Tab, Ctrl, and the arrow keys. Open **More keys** for Esc, Alt, Home, End, Page Up, and Page Down. **Terminal actions** lets you change the text size, hide the shortcut row, and review multiline clipboard text before pasting.
- **Browse and transfer files** over SSH File Transfer Protocol (SFTP). Search the current folder, sort by name or size, hide dotfiles, and pull down to refresh. Tap a file to preview text, code, logs, or images without downloading it, and tap **Edit** to change a text file and save it straight back to the server. Open a file's menu to download, rename, copy its path, or delete it. Transfers show their progress and can be canceled.
- **Review your command history** in **Library → Command history**: every command you run, grouped by day, with search and a host filter. Copy a command, save it as a snippet, or run it again from **Terminal actions → Run from history**. Shelly reads each command from the terminal screen when you press Enter, so completions and recalled commands are recorded as the shell ran them, and input the shell hides, such as passwords, is never saved. Start a command with a space to keep it out of history, or turn recording off in **Settings → Command history**.
- **Pin and duplicate hosts.** Pinned hosts appear at the top of **Home**. Duplicate a host to reuse its settings for a similar server.
- **Manage keys and commands** in the Library. Generate an Ed25519 key, import a private key, or install a public key on a server's `authorized_keys`, then switch the host to sign in with it. Review trusted fingerprints or save a command. Use **Terminal actions → Run a snippet** to find saved commands from the shell.
- **Customize the terminal** with 18 color schemes, adjustable text size, and four bundled fonts that work offline. Open **Settings → Terminal appearance**.

## Switch between Files and the terminal

![Resuming a file with unsaved edits, browsing a host and reading the last line of a wrapped preview](docs/workspace/file-sessions.png)

- Open **Files** and choose a host. Shelly keeps a separate file browser for each host, including the folder, filters, preview, scroll position and unsaved edits.
- Tap the **terminal** icon from a folder, preview or editor, run commands, then tap the **folder** icon in the shell to return. Use **File actions → Reload from server** to refresh a preview after changing a file elsewhere. **Jump to bottom** and **Jump to top** move through long previews.
- Choose **File actions → Minimize to Connections** to leave a file open. Resume it from **Home → Open files**. The close button there ends that file session and asks before discarding unsaved edits. Closing a shell leaves the file browser available.
- Sessions offers recovery for encrypted local drafts. Save important edits before quitting or changing a host. Recent keystrokes and open file tabs can be lost if Android stops the app.
- Long-press terminal output to select a word. Drag a handle to adjust the range and tap **Copy**. **Terminal actions → Select visible text** selects the current screen. For pasting, use **Terminal actions → Paste from clipboard**.

## AI Assistant

| Provider settings | Library chat | Example reply |
| --- | --- | --- |
| <img src="docs/workspace/provider.png" width="240" alt="Base URL, API key, model ID and connection controls"> | <img src="docs/workspace/assistant.png" width="240" alt="Six prompts for working with commands and output"> | <img src="docs/workspace/answer.png" width="240" alt="Example reply with a shell command, copy and bookmark buttons"> |

AI is off by default. To set it up in this preview, open **Settings → AI Assistant**.

1. Enable the assistant and enter the base URL for a provider that supports OpenAI Chat Completions. For example, use `https://api.openai.com/v1` or `https://openrouter.ai/api/v1`. Shelly preserves the path prefix and adds `/v1` if omitted. HTTP works only on the Android device’s own loopback address.
2. Enter a bearer API key if your provider requires one. Tap **Fetch models** to search the result of `GET /v1/models`, or enter a chat model ID directly.
3. Tap **Test connection** to send a short request to `POST /v1/chat/completions`. Provider charges may apply. If the server does not support streaming, turn off **Stream responses**. Add any custom instructions, then tap **Save**.
4. Ask a question in **Library → AI Assistant**, or tap the sparkle icon in a terminal. If you select terminal text first, the assistant opens **Review output** with that selection, even when the keyboard closes. Review up to 12,000 characters, remove secrets and tap **Attach**. You can also use **+** to choose selected text or visible output. Only **Send** shares the reviewed text with the provider.
5. Copy a code block or bookmark it as an encrypted snippet. In a connected terminal, **Insert** shows a confirmation for a single line. Check the active prompt first. Shelly pastes the text without pressing Enter. Multiline scripts are available to copy or save.
6. To run a single line in one tap, enable **Settings → AI Assistant → Show Run button** and tap **Save**. This is off by default. **Run** sends the command and Enter immediately to the connected terminal, without confirmation. Check the full command, active host and prompt first. Any input already at the prompt may be submitted along with the command. If command history is enabled, these entries are labeled **AI**.

Each terminal session has a separate in-memory conversation. The provider receives your instructions, question, up to six earlier exchanges from that chat, and any output you explicitly attach. Retrying resends that attachment. Follow-ups can include details quoted in prior replies. Shelly never automatically attaches terminal output, SSH credentials or command history. Closing a session clears that chat. **Clear conversations** and disabling AI stop replies and clear all local chats. The provider may retain its own records.

## Data and security

Shelly connects directly to the servers you configure and stores host profiles, fingerprints, and preferences on your device. It encrypts passwords, private keys, passphrases, AI API keys, snippets, and command history with a key backed by Android Keystore. Changing providers removes the old API key when you save. Disabling AI keeps the key available for later use unless you choose **Remove saved key**. You can require device authentication to unlock the app and enable strict host key checking to reject changed fingerprints.

## Verify the terminal and automation fix

Run `python3 app/src/test/icu_regex.py path/to/app-release.apk` with Linux ICU installed. This checks the patterns against ICU, including the exact command template inside the optimized APK. The JVM suite uses a different regex engine.

## Build from source

Use JDK 17 and Android SDK Platform 35. Open the project in Android Studio or run the Gradle wrapper from the repository root.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Build a debug APK | `./gradlew :app:assembleDebug` | `.\gradlew.bat :app:assembleDebug` |
| Build an optimized preview | `./gradlew -PshellyPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true :app:assembleRelease` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.\gradlew.bat :app:assembleRelease` |
| Run unit and Compose UI tests | `./gradlew :app:testDebugUnitTest` | `.\gradlew.bat :app:testDebugUnitTest` |
| Run lint | `./gradlew :app:lintDebug` | `.\gradlew.bat :app:lintDebug` |

Find the APKs under `app/build/outputs/apk/`. The optimized preview uses R8 and resource shrinking with the debug package name and local debug signing key. Android requires the same signing key to update an installed preview. For a separate installation named **Shelly Preview** (package `com.shelly.app.preview`), add `-PshellySideBySide=true` alongside `-PshellyPreview=true`. Each installation has its own data. For public distribution, build without the preview flag and sign with your Android release key.

For the bundled Mosh executable, licensing, and native bridge build instructions, see [native/README.md](native/README.md).

Shelly uses Jetpack Compose for its UI, JSch for SSH and SFTP, and xterm.js for the terminal. [Bundled font and color scheme notices](app/src/main/assets/terminal/)
