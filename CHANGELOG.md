# Shelly 0.15.0 · Guided tools and custom terminal keys

- **Automation** now has Build, Targets and Results tabs. Tap the info icon for a Disk usage walkthrough. Search saved hosts, review one step at a time and see passed, failed and skipped hosts with their output. Production hosts still require individual selection and extra review. Review retries before running them.
- **Access & tunnels** separates SSH options, saved tunnels and OpenSSH imports. Tap the info icon for guidance on MFA, Mosh, proxies, certificates and port forwarding. The Tunnels tab shows the direction of each connection and the active count. Search profiles, filter by status and use the profile menu to edit, duplicate or delete a stopped tunnel.
- **Customize shortcut keys** opens from Sessions, the terminal’s three-dot **More keys** menu or **Settings → Features & navigation → Shortcuts**. Hold and drag a key to change its priority or move it to another section. The row menu offers the same moves. **Available** keeps unused keys out of the terminal.
- **New shortcut** creates a Ctrl or Alt combination, special key, single-line text insert or link to a saved snippet. Pick a label, icon, color and placement. Insert leaves Enter to you. Snippets open for review. Key combinations send immediately and some can submit input.
- Tap **Save** to apply one layout across all sessions. Existing key orders carry over. Reset restores the original bar and menu and keeps custom keys in Available. The encrypted backup includes your layout and inserted text. Avoid storing secrets in shortcuts.

# Shelly 0.14.0 · App backgrounds

Open **Settings → Appearance → App background**. Select **Default**, **Ambient mesh**, **Aurora glow**, **Dotted grid**, **Topographic lines** or **Circuit pattern**. Shelly draws each style in Compose. No wallpaper downloads, photo permissions or new libraries are needed.

- Tap a tile to apply it immediately. The expand icon previews the entire background. Back or **Close preview** returns to the picker.
- Set the intensity from 10% to 100% for any custom style. The slider is shared between styles. Restoring **Default** brings back the original solid background and keeps your preferred intensity for next time.
- Backgrounds follow System, Light and Dark appearance. The app accent, terminal palette and file preview colors stay independent.
- Existing installations keep **Default** until you choose a pattern. Encrypted settings backups include the style and intensity. Resetting feature visibility leaves both unchanged.

# Shelly 0.13.0 · Customize your workspace

Open **Settings → Features & navigation**. Existing installations keep their current layout until you change it.

- **Features** lets you hide Sessions, Monitor or Library on both the phone bar and tablet rail. Home and Settings stay available. Hide Automation, SSH tunnels or Recent connections separately. Turn off the session count or tmux controls without closing shells.
- **Shortcuts** lets you choose each Home shortcut and the Files and New tab buttons in the terminal. Hiding History only hides the shortcut. To stop recording commands, use **Settings → Security → Command history**.
- **Defaults** lets you start Monitor paused, select a refresh interval, hide container views or make Monitor read-only. Read-only applies to Monitor actions. It does not restrict the SSH account or commands run elsewhere.
- Set the default Automation timeout, parallel execution and stop-on-error behavior. Reviews and production approvals stay in place.
- Choose Local, Remote or SOCKS for new tunnels and optionally review the host and endpoints before starting. The tunnel editor now has its own scrollable screen. Stop active tunnels before hiding their controls. SSH authentication settings remain accessible when forwarding is hidden.
- These preferences travel with encrypted settings backups. The reset button restores the original feature layout and tool defaults without changing other preferences, credentials or saved profiles. About retains the original purple Shelly logo.

# Shelly 0.12.2 · Original logo

The original purple Shelly icon is back at the top left of Home and the top right of Sessions, Monitor, Library and Settings. It keeps its original colors in light and dark mode. The tablet rail and other in-app brand marks use the same artwork. The launcher icon is unchanged.

# Shelly 0.12.1 · Find output, menus and Monitor

- **Terminal** — Choose **Find output** in Terminal actions or search a selection. Search shares the toolbar with the match counter and arrows. Typing highlights a match. Use the keyboard search key to move forward, or the arrows to cycle in either direction. Close search to access the selection actions. Matching is literal and case-sensitive.
- **Menus** — Rounded popups share icon spacing and colors across the app. Files, Monitor and Access use the same searchable host sheet with pinned hosts first, endpoint details and a check for the selected host.
- **Monitor** — All six sections fit in the section picker. Pause and resume updates or select a 5, 15 or 30 second interval. Refresh while paused takes one reading. Memory and disk gauges show resource use. The CPU trend includes averages and peaks once enough samples arrive.
- **Processes** — Scan command names, PID, owner, CPU, RAM and elapsed time. Filter the list or switch the sort order between CPU and memory. Open the row menu to review termination.
- **Services and containers** — Check status and open the logs for one service, Docker container or Podman container. Use the back gesture or close the log target to return. Server actions still require confirmation.
- **Journal and details** — Selectable log text highlights warnings and failures. Expand system details for the underlying readings.

# Shelly 0.12.0 · Appearance and navigation

- Choose **System**, **Light** or **Dark** in Settings. Android 12 and newer can use your wallpaper accent. The five fixed accents work on all supported versions. Saved settings from 0.11.1 keep their dark interface and accent. The terminal palette stays independent.
- Home has a new in-app mark, a redesigned Quick connect field and a separate highlight for connected shells. Home and Sessions now have distinct symbols. The rounded dock and tablet rail show the selected destination with a filled icon.
- Find open file workspaces in Sessions, use **Shell here** from Files, and switch back with the folder button. File previews, favorites, terminal shortcuts, AI actions and runbooks use a consistent set of line icons.
- Monitor shows CPU readings as a line chart and distinguishes memory from root disk use. The Library and Settings screens have clearer action groups and wrap controls on small screens.

The app includes adapted [Lucide](https://lucide.dev/) icons. The license is bundled under `assets/licenses/Lucide.txt`.

# Shelly 0.11.1 · Stability and workspace update

This update addresses a crash when opening a terminal, opening Automation or previewing files. Android uses ICU for regular expressions. The template parser in 0.11.0 used unescaped closing braces that desktop Java accepted and ICU rejected during initialization. The template now escapes both braces. Checking whether a server is marked for production no longer loads the parser.

## Daily use

- Open a host’s files directly from Home. Start a connection from Sessions or Monitor when no servers are saved. On narrow screens the terminal selection toolbar uses compact copy and search controls.
- Switch tabs with a bounded host picker. Only the active shell keeps a WebView. Background sessions retain their SSH connection and a recent output buffer. Switching can reset selection, scroll position or zoom. Use **Reload terminal** if the display stops responding.
- Find duplicate, rename, reorder and disconnect actions in the session menu. Use the folder button to jump back into files.
- Choose a host in Monitor and Access & tunnels using a searchable list. Monitor shows memory and disk use plus CPU history when the server provides those readings. Expand **System details** for the raw values.
- Automation previews the selected command and selects newly added steps. Open **Notes & saving** to give a runbook a name or save a snippet. Review the target list and expanded command before running. Removal now requires confirmation.
- Navigation uses a rounded phone dock, tablet rail and consistent back controls. Settings, Library, backup, access and connection screens use the same spacing and typography.

## Engineering checks

Run `python3 app/src/test/icu_regex.py path/to/app-release.apk` on Linux with Python 3 and ICU. This checks literal Kotlin patterns and the template in the APK's DEX files. The JVM and Compose test suite includes opening two tabs for one host, selecting a command with parameters, reviewing a target and canceling. The optional loopback integration test opens an interactive SSH terminal and runs a parameterized command.

# Shelly 0.11.0

Six milestones since 0.5.3 Preview 3. The final build uses version code 19 and supports Android 8.0 and later. This tree builds all six milestones together.

## 0.11.0 · Automation

- Open **Library → Automation**. Start with a saved snippet or a built-in command. Write one command per line and save the runbook with notes, expected results and recovery instructions.
- Add parameters as standalone arguments. Try `du -sh -- {{folder:path}}`, `tail -n {{count:number}} -- {{log:path}}` or `systemctl status {{service:nginx|apache2}}`. Use `{{name}}` for text. Check the expanded command before running.
- Pick hosts by group, tag or individual checkbox. **Mark production** excludes a host from group selection, requires a second confirmation, and hides one-tap AI Run for that host.
- Review each step and all target endpoints. Run sequentially or on up to three hosts in parallel. Set a timeout, stop scheduling after a failure, inspect each exit status, duration and output, or review a retry for one host.
- Each command starts its own SSH exec channel. A working directory or variable set in one step does not persist into the next. Canceling a batch stops local work. Check the server for processes that may have continued after disconnect.

## 0.10.0 · Access and tunnels

- **Library → Access & tunnels** manages local, remote and dynamic SOCKS forwarding. Saved tunnels can be started, stopped, edited or duplicated. Check server policies before using remote forwarding, since they determine the actual listening address.
- Preview simple OpenSSH Host blocks and jump aliases before import. Configure an HTTP or SOCKS5 proxy, nonsecret environment variables and keyboard-interactive authentication per host. Test SSH before leaving setup.
- Generate RSA-3072 and ECDSA P-256 keys alongside Ed25519. Attach a matching OpenSSH user certificate to a saved key. The server decides whether to trust the certificate.
- Enable Mosh per direct host with a working SSH login, reachable UDP ports, a UTF-8 locale and `mosh-server`. Jump hosts and proxies require SSH. See [native sources and notices](native/README.md).

## 0.9.0 · AI assistance

- **Settings → AI Assistant → Providers & privacy** saves named OpenAI-compatible profiles, routes hosts to a provider, controls conversation context and idle expiry, and offers Allow, Review only and Off per host.
- Review selected terminal text or monitor output before attaching it. Masking catches common secret patterns. Check the outgoing text yourself.
- Request an edit for selected file text or a small draft. Inspect individual changes and apply selected lines to the draft. Saving to the server remains a separate action.
- AI Run stays off by default. When enabled, tapping Run sends a single line and Enter immediately to one terminal. There is no AI broadcast mode.

## 0.8.0 · Monitor

- Choose a Linux host to sample CPU, memory, swap, uptime, load, filesystems, temperature and network and disk activity over SSH. CPU and rates need two readings. Pause, refresh or change the interval. Sampling stops when the screen leaves the foreground.
- Filter processes, inspect systemd services and journals, and view Docker or Podman containers and logs. Availability depends on host tools and user permissions.
- Inspect the command and target before confirming an action. Shelly does not automatically elevate privileges.

## 0.7.0 · Files and backups

- Keep files open in tabs, switch between shells and folders, favorite locations, and optionally follow a shell that reports its directory with OSC 7. Batch copy, move or change permissions. Transfer folders and accept a file shared from Android.
- Check **Sessions** for queued work. Pause and resume a live transfer, cancel it, or retry from the beginning. Transfer jobs live in memory. Check partial folders before retrying.
- Edit with indentation, undo, redo, search and replace, line navigation, local revisions and change review. Reopen a matching draft after an interruption. Remote changes still require review before overwriting.
- **Settings → Backup & restore** uses an authenticated AES-256-GCM archive with Argon2id. Use a unique passphrase of at least 12 characters. Hosts, settings, snippets and workspace preferences are included. Passwords, exportable SSH keys with passphrases, and AI keys each require a separate opt-in. The archive excludes command history, drafts, chat messages and trusted host fingerprints.
- Restore replaces profiles and credentials, including credentials omitted from the archive. Export the existing setup first. Verify server fingerprints, restore missing credentials and check any saved commands before connecting.

## 0.6.0 · Sessions and navigation

- A rounded dock links Home, Sessions, Monitor, Library and Settings. Wide screens use a side rail.
- Open independent tabs on the same host, rename, duplicate, reorder and close them. Restore the previous workspace or reconnect after a network interruption without replaying startup commands.
- A fresh SSH connection starts a new shell. Use named tmux sessions to keep remote work running across disconnects. The server must have tmux installed.
- Search scrollback, zoom with two fingers, customize shortcut keys and use F1–F12. Select the last command's output with OSC 133 shell integration, or the visible screen when markers are unavailable.
