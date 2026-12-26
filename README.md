<img src="docs/shelly-spiral-shell.svg" width="72" height="72" alt="Shelly spiral-shell logo">

# Shelly

Shelly is an Android SSH client for managing servers from a phone or tablet. Keep multiple shells and files open, inspect Linux servers, and run reviewed commands across selected hosts.

Shelly includes the [native Compose redesign](docs/redesign/README.md).

**[What changed in 0.26.0](CHANGELOG.md)** · Android 8.0+

[Download Shelly 0.26.0](https://github.com/nullstacks/shelly/releases/download/v0.26.0/Shelly-0.26.0-release.apk) · [All releases](https://github.com/nullstacks/shelly/releases)

## Appearance

Shelly uses a single rounded, two-tone vector set. The launcher and Classic navigation symbols are unchanged. Select an operating system under **Edit host → System** or choose **Automatic** for identification after the next trusted SSH sign-in. Old profiles retain their saved OS. The app never downloads icons from a server.

| Operating systems | Files | Host editor |
| --- | --- | --- |
| <img src="docs/redesign/systems-light.png" width="240" alt="Host operating system logos"> | <img src="docs/redesign/file-art-dark.png" width="240" alt="File and folder artwork"> | <img src="docs/redesign/system-picker.png" width="240" alt="Operating system selector"> |

See the [icon design guide](ICONS.md) and [brand sources](icons/brands/SOURCES.md).

## Local Linux on your phone

Turn on **Settings → Local Linux** to run a real Alpine Linux shell on the device, with no server and no root access needed. It's off by default. Shelly downloads the official Alpine 3.25 minirootfs (a few megabytes) only after you enable it, checks its SHA-256 and unpacks it into private app storage. It runs under PRoot.

- **Home → This device** opens a terminal. Use `apk add` to install packages such as `python3`, `git`, `htop` or `openssh-client`.
- **Files** works on the local system the same way it works over SFTP: browse, preview, edit, upload, download, rename, copy, chmod and delete. **Shell here** opens a terminal in the current folder.
- Linux runs inside the app sandbox as an unprivileged process. It doesn't have systemd, a kernel of its own, or access to other apps' data. Some `/proc` files are emulated so tools like `htop` still work.
- **Remove** deletes the whole rootfs and everything you installed into it. Closing a tab ends its Linux processes.

## Terminal and files workspace

- **Long-press a file** to start selecting. Download, copy, move, delete or change permissions for the whole selection. **File tools** creates files and folders, uploads a folder and opens favorite or recent folders.
- **+ → New terminal / New files tab** from either workspace. Pick a host, then switch between SSH shells and file locations in the same connection strip. Two files tabs can browse different folders on the same host. Switching leaves their current folders, previews and drafts in memory.
- **Settings → Terminal appearance → Connection bar position** is where you choose **Top** or **Bottom**. The connection strip and collapsed key rail have matching heights. The redundant Files button and Browse files option are gone from the terminal; use **+ → New files tab**.
- **…** opens a compact four-column tray. Scroll vertically to reach the other keys. Your edited shortcut order and the terminal arrow keys are unchanged. Very short layouts use a scrollable menu to keep output visible.
- Pinch in or out to resize terminal text. Once you lift your fingers, the current size is saved and reflected in **⋮ → Text size** and **Settings → Terminal appearance**. The +/− text controls start at that size, and opening another terminal keeps it.
- The upload icon beside the keyboard button opens Android’s document picker. Review the host and destination before approving. Shelly uses SFTP and stores the selected file in a new private `/tmp/shelly-…/` folder rather than replacing a remote file. The progress strip has a cancel button. When it finishes, **Copy remote path** gives you the path without typing into the terminal. Normal SSH uploads reuse the open authenticated session; a transport without an SFTP channel uses the saved host’s authenticated SSH connection.
- Temporary files are subject to the server’s own cleanup rules. A dropped connection can leave an incomplete temporary file. Shelly does not execute the uploaded file.

| 4 × 4 shortcut tray | Independent files tabs | Upload progress |
| --- | --- | --- |
| <img src="docs/workspace/terminal-more-keys.png" width="240" alt="Compact vertically scrolling shortcut grid"> | <img src="docs/workspace/parallel-files-tabs.png" width="240" alt="Independent report and log folders in the files workspace"> | <img src="docs/workspace/terminal-uploading.png" width="240" alt="Progress and cancel for a selected file"> |

## Recent activity and tmux

Open **Recent activity** from Home or **Library → Recent connections**. Each saved host appears once under the date of its last connection. Search by host, address, group, or tag, or filter by **Connected** and **Pinned**. Tap a host to open its shell or use the folder button to browse files. The row menu opens command history for that host, changes its pin, or removes its last connection time. Clearing recents keeps saved hosts, credentials, command history, and open sessions.

In **Sessions**, expand **tmux** on a remote host. Each row shows the window count and whether a client is attached. Tap the row to attach, or choose **New session** and enter a name. To leave processes running, press Ctrl+B, then D. To stop a session, open its row menu and confirm **Terminate**.

| Recent activity | tmux sessions |
| --- | --- |
| <img src="docs/workspace/recent-light.png" width="280" alt="Hosts grouped by last connection date"> | <img src="docs/workspace/tmux-dark.png" width="280" alt="Attached and detached tmux sessions with window counts"> |

## Sessions and Files

- **Sessions** shows up to seven rendered lines from the last visible screen of each open shell. This is a read-only last view, not live output from a hidden shell. Use **Resume** to work in the shell again. Files tabs stay in compact rows below it.
- Previews are held only in memory while the session is open. They do not capture keystrokes, open a connection, save a transcript, or share output with any model. The last viewed lines themselves can contain sensitive data: turn off **Settings → Terminal appearance → Session previews** when needed. Sessions previews are protected in Android Recents. On Android 8–12, the same protection also blocks screen capture while Sessions previews are enabled and shells are open.
- **Files** keeps the labeled **Shell here** action to open a shell in the current directory, without the extra toolbar icon. The expanded shortcut tray blends into the selected terminal color; the rounded keys remain distinct.

| Sessions · read-only snapshots | Files · Shell here |
| --- | --- |
| <img src="docs/workspace/terminal-session-previews.png" width="240" alt="Two SSH cards with distinct terminal excerpts and a compact Files row"> | <img src="docs/workspace/files-single-shell-action.png" width="240" alt="Files toolbar without a duplicate terminal action"> |

## Try the new assistant

| Choose a mode | Inspect the request | Read a diagnosis |
| --- | --- | --- |
| <img src="docs/workspace/assistant-dark.png" width="240" alt="Shelly assistant modes in dark theme"> | <img src="docs/workspace/context-dark.png" width="240" alt="Request preview with history options and a masked test token"> | <img src="docs/workspace/diagnosis-dark.png" width="240" alt="Example diagnostic reply from a test provider"> |

After [setting up a model](#ai-assistant), open **Library → AI Assistant → Try a sample log**. Shelly highlights a possible cause locally. **Focus errors** keeps the relevant lines with their neighbors. **Restore lines** undoes the selection. **Attach** prepares a draft, not a request. Open **Context** to check the destination, instructions and included messages. **Send** contacts the selected model; only that provider determines the actual response. The screenshots use sample data and a mock provider.

## Arrange terminal shortcuts

Open **More keys (•••) → Customize shortcut keys** in the terminal. You can also open the editor in **Sessions** or **Settings → Features & navigation → Shortcuts**. Hold a key and drag it to its new position, or use its menu to move it. The first keys appear first on narrow screens. Drop a key in **Available** to hide it.

**New shortcut** lets you add a Ctrl or Alt combination, a special key, single-line text or a saved snippet. Text inserts without Enter. Snippets open for review, including any variables. Key combinations take effect immediately. Tap **Save** to apply the layout to all hosts. Reset keeps custom shortcuts in Available.

| Shortcut order | Create a shortcut | Tunnel profiles |
| --- | --- | --- |
| <img src="docs/workspace/shortcut-editor.png" width="240" alt="Drag handles and terminal bar preview"> | <img src="docs/workspace/new-shortcut.png" width="240" alt="An Interrupt key for Ctrl+C"> | <img src="docs/workspace/tunnels.png" width="240" alt="Saved tunnel with port direction, state and Start button"> |

## Guided tools

In **Library → Automation**, try **Disk usage**, then **Choose targets**. Check the command and hosts before running a step. Results show each host’s output. Production hosts require an extra review. Stopping a batch may leave remote work running.

In **Library → Access & tunnels**, choose a host and save the connection options before testing SSH. Open **Tunnels** to create or start a profile. Local and SOCKS profiles listen on the phone. Remote profiles ask the SSH host to listen. Check the server policy and who can reach the service before starting. Tap the info icon on either tool for its walkthrough.

## Animations and file transfers

Open **Settings → General → Animations** to choose **Smooth**, **Fast**, or **Off**. The preference applies across the Compose interface and respects Android's animation scale.

Drag the scrollbar at the right edge of a text preview to move through long files. Transfer cards show the active file, speed, and progress. When the file size is available, the card also shows the percentage and estimated time remaining.

| Animation settings | Transfers | File preview |
| --- | --- | --- |
| <img src="docs/workspace/app-motion.png" width="240" alt="Animations in General settings"> | <img src="docs/workspace/transfer-cards.png" width="240" alt="An upload and a paused download"> | <img src="docs/screenshots/preview.png" width="240" alt="Python file with a draggable scrollbar"> |

## App backgrounds

Choose **Settings → Appearance → App background** to switch between Default, Ambient mesh, Aurora glow, Dotted grid, Topographic lines and Circuit pattern. Tap a tile to apply it, use the slider to adjust its intensity, then tap the expand icon to see it full screen. **Color** can match the theme and accent, keep the original artwork colors, or use one of six fixed colors. Dots, contours and circuits also have a **Pattern size**. The backgrounds adapt to every appearance. Terminal colors and file previews stay independent.

| Dark appearance | Light appearance | Aurora glow on Home |
| --- | --- | --- |
| <img src="docs/workspace/background-picker.png" width="240" alt="The six backgrounds with Ambient mesh selected"> | <img src="docs/workspace/background-picker-light.png" width="240" alt="Circuit pattern selected with intensity controls"> | <img src="docs/workspace/home-aurora.png" width="240" alt="Warm gradient around the Home heading and rounded navigation"> |

## Customize Shelly

Open **Settings → Features & navigation** to choose the tabs, tools and shortcuts you use. You can hide Monitor, Sessions and Library individually. The bar and tablet rail update immediately. Home and Settings always stay available. Hiding a feature preserves its data.

| Features | Shortcuts | Tool defaults |
| --- | --- | --- |
| <img src="docs/workspace/features.png" width="240" alt="Monitor turned off with four tabs remaining"> | <img src="docs/workspace/shortcuts.png" width="240" alt="Home and terminal shortcuts"> | <img src="docs/workspace/tool-defaults.png" width="240" alt="Paused, read-only Monitor and Automation preferences"> |

Use **Defaults** to configure Monitor, Automation and SSH tunnels. Turn a tool on in **Features** to see its defaults. Read-only Monitor removes server action menus within Monitor. Automation still requires review. Tunnel profiles keep their original type. The reset button on this page restores feature settings only.

## Home screen widgets

Add them from **Settings → Widgets**, or touch and hold your home screen and choose **Widgets**. All three can be resized and follow Shelly's appearance and accent.

- **Hosts** opens a shell or Files on a saved host. Show all hosts, pinned hosts or one host.
- **Server health** shows CPU, memory and disk for one Linux server, plus recent CPU history at the largest size. Tap refresh for a new reading, or tap the widget to open Monitor. Rings turn amber at 75% and red at 90%.
- **Open sessions** returns you to a shell that is still open.

Automatic health checks are off by default. You can turn on a check every 30 minutes or every hour for each widget. Android may delay them to save battery. A widget never accepts a new server fingerprint or asks for a sign-in code; it shows **Needs sign-in** instead. After a refused sign-in, automatic checks stop until a refresh or Monitor succeeds.

Widgets stay readable while Shelly is locked. Opening anything from one still needs your unlock. The last 24 readings for each server are encrypted on this device, left out of backups and deleted with the host.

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
- Choose **Settings → Appearance** for System, Light, Dim or Dark. Dim uses soft charcoal; Dark uses pure black. System uses Dim when your phone is in dark mode. Choose a fixed app accent or use your Android wallpaper colors on Android 12 and newer. Terminal colors stay independent. See the [dark workspace](docs/workspace/welcome-dark.png) and [server metrics](docs/workspace/health-summary.png).

<details>
<summary>Screenshots from the 0.5.2 release</summary>

| Connections | Terminal | File browser |
| --- | --- | --- |
| <img src="docs/screenshots/connections.png" width="240" alt="Quick connect, an open SSH session, and recent hosts"> | <img src="docs/screenshots/terminal.png" width="240" alt="SSH terminal layout with a compact host tab and shortcut keys"> | <img src="docs/screenshots/sftp.png" width="240" alt="Remote files under a compact host and folder card, with search and sort in the top bar"> |
| **File preview** | **Text editor** | **Command history** |
| <img src="docs/screenshots/preview.png" width="240" alt="A Python file previewed with line numbers, with copy, edit, and download actions"> | <img src="docs/screenshots/editor.png" width="240" alt="Editing a Python file on the server, with unsaved changes and the cursor position"> | <img src="docs/screenshots/history.png" width="240" alt="Commands run today on Dev box, newest first"> |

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

1. Download the APK from the [latest release](https://github.com/nullstacks/shelly/releases/latest) and open it on Android.
2. In **Home**, choose **New host** or paste an SSH command such as `ssh user@server.example -p 22` into **Quick connect**.
3. Enter your credentials and compare the displayed server fingerprint with one from your server administrator before trusting it.

Stable releases use `com.shelly.app`. The preview uses `com.shelly.app.debug` and a separate debug signing certificate. It can update an earlier preview signed with the same key.

## What you can do

- **Connect over SSH** with passwords or keys. Set up a jump host, keepalives, a startup command, or agent forwarding per host.
- **Switch between live shells** with terminal tabs. Use **Terminal actions → Close session** to disconnect a shell.
- **Keep sessions running in the background.** Shelly shows a notification while shells stay connected after you leave the app. Tap **Disconnect all** there to end them, or turn this off in **Settings → Background sessions**. Fully stopping Shelly closes all sessions.
- **Lock the keyboard** with the padlock in the shortcut bar. Tapping the terminal then scrolls and selects without opening the on-screen keyboard.
- **Use terminal shortcuts** for Tab, Ctrl, and the arrow keys. Open **More keys** for Esc, Alt, Home, End, Page Up, and Page Down. **Terminal actions** lets you change the text size, hide the shortcut row, and review multiline clipboard text before pasting.
- **Browse and transfer files** over SSH File Transfer Protocol (SFTP). Search the current folder, sort by name or size, hide dotfiles, and pull down to refresh. Tap a file to preview text, code, logs, or images without downloading it, and tap **Edit** to change a text file and save it straight back to the server. Open a file's menu to download, rename, copy its path, or delete it. Transfers show their progress and can be canceled.
- **Review your command history** in **Library → Command history**. Search by command or host and filter by host or source. Clearing history removes only matching entries after confirmation. Tap the copy icon to copy a command, save it as a snippet, or run it again from **Terminal actions → Run from history**. Shelly reads each command from the terminal screen when you press Enter, so completions and recalled commands are recorded as the shell ran them, and input the shell hides, such as passwords, is never saved. Start a command with a space to keep it out of history, or turn recording off in **Settings → Command history**.
- **Pin and duplicate hosts.** Pinned hosts appear at the top of **Home**. Duplicate a host to reuse its settings for a similar server.
- **Manage keys and commands** in the Library. Generate an Ed25519 key, import a private key, or install a public key on a server's `authorized_keys`, then switch the host to sign in with it. Review trusted fingerprints or save a command. Use **Terminal actions → Run a snippet** to find saved commands from the shell.
- **Customize the terminal** with 18 color schemes, adjustable text size, and four bundled fonts that work offline. Open **Settings → Terminal appearance**.

## Switch between Files and the terminal

![Open files and saved drafts](docs/workspace/file-sessions.png)

- Open **Files** and choose a host. Shelly keeps a separate file browser for each host, including the folder, filters, preview, scroll position and unsaved edits.
- Tap the **terminal** icon from a folder, preview or editor, run commands, then tap the **folder** icon in the shell to return. Use **File actions → Reload from server** to refresh a preview after changing a file elsewhere. **Jump to bottom** and **Jump to top** move through long previews.
- Choose **File actions → Minimize to Connections** to leave a file open. Resume it from **Home → Open files**. The close button there ends that file session and asks before discarding unsaved edits. Closing a shell leaves the file browser available.
- Sessions offers recovery for encrypted local drafts. Save important edits before quitting or changing a host. Recent keystrokes and open file tabs can be lost if Android stops the app.
- Long-press terminal output to select a word. Drag a handle to adjust the range and tap **Copy**. **Terminal actions → Select visible text** selects the current screen. For pasting, use **Terminal actions → Paste from clipboard**.

## AI Assistant

| Provider settings | Library chat | Example reply |
| --- | --- | --- |
| <img src="docs/workspace/provider.png" width="240" alt="Base URL, API key, model ID and connection controls"> | <img src="docs/workspace/assistant.png" width="240" alt="Choose a response mode or open a sample log"> | <img src="docs/workspace/answer.png" width="240" alt="Example reply with a shell command, copy and bookmark buttons"> |

AI is off by default and uses your own provider account. To set it up, open **Settings → AI Assistant**.

1. Enable the assistant and pick a provider: **OpenAI**, **Anthropic**, **OpenRouter**, **Groq**, **Ollama** or **Custom**. A preset fills in the base URL. Custom accepts any endpoint that supports OpenAI Chat Completions; Shelly preserves the path prefix and adds `/v1` if omitted. HTTP works only on the Android device’s own loopback address. Saved providers, per-host access and memory are under **Advanced**.
2. Enter a bearer API key if your provider requires one. Tap **Fetch models** to search the result of `GET /v1/models`, or enter a chat model ID directly.
3. Tap **Test connection** to send a short request to `POST /v1/chat/completions`. Provider charges may apply. If the server does not support streaming, turn off **Stream responses**. Add any custom instructions, then tap **Save**.
4. Ask a question in **Library → AI Assistant**, or tap the sparkle icon in a terminal. In a terminal, the visible output is attached automatically; tap **Review attached output** to check it or ✕ to remove it, or turn off **Attach visible output** in settings. Tapping **Diagnose**, **Explain** or **Review** writes a starter question into the composer. If you select terminal text first, the assistant opens **Review output** with that selection, even when the keyboard closes. Review up to 12,000 characters, remove secrets and tap **Attach**. You can also use **+** to choose selected text or visible output. Only **Send** shares the reviewed text with the provider.
5. Copy a code block or bookmark it as an encrypted snippet. In a connected terminal, **Insert** shows a confirmation for a single line. Check the active prompt first. Shelly pastes the text without pressing Enter. Multiline scripts are available to copy or save.
6. To run a single line in one tap, enable **Settings → AI Assistant → Show Run button** and tap **Save**. This is off by default. **Run** sends the command and Enter immediately to the connected terminal, without confirmation. Check the full command, active host and prompt first. Any input already at the prompt may be submitted along with the command. If command history is enabled, these entries are labeled **AI**.

**Ask** is for general questions. **Diagnose** requests evidence, likely cause and a non-destructive next check. **Explain** asks for a plain-language breakdown. **Review** asks about risks and safer alternatives. Follow-up chips only fill the input. Edit or discard them freely.

**Context** shows the outgoing text, model and endpoint. Expand **System instructions** to inspect the prompt, including the selected mode. Choose **None**, **Last only**, or the configured number of recent exchanges. Only completed exchanges are used; older messages are bounded to 8,000 characters each and 24,000 in total. Shortening triggers review. Retrying uses the original mode and a new confirmation, with no more history than before. The prior attachments themselves are excluded from follow-ups; earlier answers can still quote them.

Sensitive patterns such as common tokens, authorization headers and private key blocks are masked locally. This is a best-effort filter: inspect your text manually, including filenames and private addresses. Shelly does not add the on-device clue to the request. The API credential is sent separately to authenticate to the selected endpoint and is never shown in the request preview.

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
| Build this isolated Terminal preview | `./gradlew -PshellyPreview=true -PshellySideBySide=true -PshellyTerminalPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true -PshellySideBySide=true -PshellyTerminalPreview=true :app:assembleRelease` |
| Build for the existing AI preview channel | `./gradlew -PshellyPreview=true -PshellySideBySide=true -PshellyAiPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true -PshellySideBySide=true -PshellyAiPreview=true :app:assembleRelease` |
| Build an optimized preview | `./gradlew -PshellyPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true :app:assembleRelease` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.\gradlew.bat :app:assembleRelease` |
| Run unit and Compose UI tests | `./gradlew :app:testDebugUnitTest` | `.\gradlew.bat :app:testDebugUnitTest` |
| Run lint | `./gradlew :app:lintDebug` | `.\gradlew.bat :app:lintDebug` |

The Terminal preview flags create **Shelly Terminal Preview** (`com.shelly.app.terminal.preview`). The AI preview flags retain the earlier `com.shelly.app.ai.preview` package, but Android only permits upgrades signed by the same key as the installed app. For local builds, keep your local preview signing key. Never uninstall an app containing settings or data you still need.

Find the APKs under `app/build/outputs/apk/`. The optimized preview uses R8 and resource shrinking with the debug package name and local debug signing key. Android requires the same signing key to update an installed preview. For a separate installation named **Shelly Preview** (package `com.shelly.app.preview`), add `-PshellySideBySide=true` alongside `-PshellyPreview=true`. Each installation has its own data. For public distribution, build without the preview flag and sign with your Android release key.

### Release signing

`app:assembleRelease` signs the release APK automatically when `keystore.properties` exists in the repository root. Both the properties file and the keystore are git-ignored, so never commit them. Preview builds (`-PshellyPreview=true`) still use the debug signing key.

```properties
storeFile=shelly-release.jks
storePassword=<password>
keyAlias=shelly
keyPassword=<password>
```

Without `keystore.properties` the release variant still builds, but the APK is left unsigned.

Back up `shelly-release.jks` and its password somewhere safe: every future update of an installed Shelly build must be signed with the same key, and losing it means shipping under a new application identity.

For the bundled Mosh and PRoot executables, their licences (PRoot is GPL-2.0; its source is linked there), and native bridge build instructions, see [native/README.md](native/README.md).

Shelly uses Jetpack Compose for its UI, JSch for SSH and SFTP, and xterm.js for the terminal. [Bundled font and color scheme notices](app/src/main/assets/terminal/)

## License and contributing

Shelly is source-available, not open source. You can use it, read the code and build it for yourself, but you may not publish it on Google Play or any other store, or distribute your own builds, without written permission. See the [license](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).

[Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [Accessibility](ACCESSIBILITY.md) · [Code of conduct](CODE_OF_CONDUCT.md)
