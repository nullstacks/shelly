# Shelly 0.35.0 · Overnight approvals and chat controls

- Leave Codex or Claude Code running on your host and reconnect to review an approval in the morning. On existing hosts, open **Chat and approvals**, review the offline approvals update and restart the agent. Shelly requests a seven-day hook timeout. The agent or session can end the request sooner.
- Open **Chat controls** to hold text drafts on your phone. Edit, reorder or remove them before sending. Choose a model or reasoning level where supported, or fork a Codex or Claude Code conversation.
- **Since you left** summarizes recent replies and completed steps. Tap a project file in a reply to preview it, or switch between Markdown and source in **File actions**.
- Files has a simpler toolbar. Use **Parent folder**, the path or Android Back to navigate up.
- Connecting terminals show falling digits. Brief loads skip the animation, and longer waits show placeholders in Files, Monitor, Git, chat and Tailscale.

# Shelly 0.34.0 · Agent workspaces and Git history

- Tap an agent’s name to switch between agents and shells by project. The sidebar shows the current branch, uncommitted changes and which sessions need your attention.
- Approve or deny routine requests from **Sessions → Agents**. Open **Review** for questions, plans, risky commands and requests on production hosts.
- Follow the commit graph in **History**. Open **Branches** to compare local and remote branches and see open pull requests and checks through the host’s GitHub CLI.
- Try the new **Relaxed** animation speed in **Settings → General**. The preview shows how fast the selection moves between tabs.
- **Library → Hosts** now hides Tailscale’s browser SSH consoles while keeping offline servers in the list.

# Shelly 0.33.0 · New Monitor and slimmer terminal bars

- **Monitor → Health** has a new layout with CPU, memory, disk and network tiles, and a chart of the last 5 minutes. Switch the chart between **Resources** and **Network**.
- See the hostname, system, uptime, load, processes and services at a glance, and how busy each CPU core is. Tap **View all** for every reading.
- The terminal’s top bar and shortcut keys take less height, so more of your output fits. The Files tabs and the key bar in agent terminals are slimmer too.
- Shortcut keys and tabs fade out as they scroll behind the fixed buttons.

# Shelly 0.32.1 · Compact Home cards

- Home keeps the Files button and options menu beside each host, even with long addresses. Long names and addresses shorten with an ellipsis.
- In **Sessions → Agents**, titles use regular weight and stay on one line.
- Fixed the Privacy Policy page’s text contrast. Privacy and Terms of Use each have their own animated shoreline.

# Shelly 0.32.0 · Tailscale and faster workspaces

- Open **Settings → About Shelly** to check GitHub for updates, download the latest release or read the guide, changelog, privacy policy and terms. Meet Shelly’s new terminal mascot.
- Open another terminal on the same trusted host using the existing SSH connection. Each tab keeps its own shell.
- Reopen folders, small text previews and Git history while Shelly checks the latest remote data. Network changes wake pending reconnects.
- Switch back to an agent within five seconds to reuse its conversation stream. Attaching to tmux and loading Git status each take fewer SSH requests.
- Choose **Smooth**, **Fast** or **Off** in **Settings → Animations**. Home and Sessions adapt to narrow screens and large text.

- Sign in with **Tailscale**. Choose it under **Authentication** and Shelly needs no key or password. The Tailscale app must be connected on your phone. If your tailnet asks you to approve a login, Shelly shows a button that opens the page.
- **Connect your tailnet** in **Hosts** to see your Tailscale devices and add one with a tap. Your API key is encrypted, and backups include it only when you choose to include API keys.
- Test a connection from the host form before you save it.
- The host form is shorter. **Advanced** stays closed until you tap it and holds the jump host, transport, startup command, keep-alive and agent forwarding. While it is closed, it lists what you have changed.
- Your SSH key is one row in the host form. Tap it to search and switch keys. A new host picks your key for you if you have only one.
- The jump host now shows the whole route drawn out.
- Choose SSH or Mosh in the host form under **Advanced**. The Mosh switch moved there from **Access & tunnels**, and your hosts keep their setting. Duplicating a host now copies it too.
- **Customize the keys for agents** separately from your shells. In an agent's terminal, open **More keys** and tap **Customize shortcut keys**, or go to **Settings → Features & navigation → Shortcuts**. Agents keep using your shell keys until you change them.
- New shortcuts can send **Shift+Tab**, which switches modes in agents such as Claude Code.
- **New notifications.** Agent alerts and open sessions match your phone's own style. Alerts show the project, the agent's logo and **Deny** and **Approve**, which still ask you to unlock first.
- When an agent needs you while you use Shelly, a card slides in at the top. Tap it to open the agent, or swipe it up to dismiss it. It follows the **Agent alerts** switch.
- Short messages inside Shelly have the new look too.
- Say what is wrong when a host has both a proxy and a jump host.

# Shelly 0.31.0 · Herdr and faster scrolling

- Scrolling inside agents now follows your finger. Before, it moved about a third as far. A quick swipe keeps going, and a touch stops it. This also helps in vim, less and tmux.
- The terminal uses the full width of the screen, with equal margins on both sides, so more text fits on each line.
- In an agent's terminal, type straight to the agent. The message box is gone, and one bar holds your keys, the microphone, the keyboard button and Enter or Stop. Chat keeps its message box.
- Typing right after you scroll up in tmux now reaches the agent.
- Add support for **Herdr**. Its agents appear in **Sessions → Agents** next to the ones in tmux, with the same chat, approvals, changes, files and web preview.
- Start agents in Herdr too. If a host has both, choose under **Run in**. Shelly remembers it for each host.
- See when agents without a chat view are working, done or need you, and get alerts for them, when they run in Herdr.
- Fix the dark strip behind day names in Command history and group names in Hosts when a background pattern is on.

# Shelly 0.30.0 · Coding agents

- Add **Agents** in Sessions. Start or open a coding agent that runs in tmux on your server, and carry on from your phone or your computer. Hide it in **Settings → Features & navigation**.
- Agents open in their full-screen mode where they have one, with no login text, shell prompt or tmux bar around them.
- Works with Claude Code, Codex, OpenCode, Pi, Hermes, Gemini, Cursor, Copilot, Qwen, Kimi, Crush, Kilo and more. **Add another agent** runs any other command.
- Claude Code, Codex, OpenCode and Pi also have a **Chat** view, with images, checklists and subagents. Turn on **Chat and approvals** for each one to use it.
- Allow or decline what an agent asks from your phone. Answering in the terminal works too.
- Add a message bar with dictation, photos, files and snippets, plus `/` commands and `@` files in chat. Dictated text never sends itself.
- See what changed in the project. Stage, discard, commit and push, or comment on a line and send it to the agent.
- Browse the project, and open its development server in **Web preview** through the SSH connection.
- Add **Agent alerts** for when an agent needs you or finishes. They arrive while Shelly stays connected in the background.

# Shelly 0.29.0 · An agent for your servers

- Add **Agent mode** to the AI assistant. Give it a task on one server and it looks around, runs commands, edits files and checks the result. Choose **Read only**, **Ask** or **Auto**. It starts at **Ask**, so changes wait for your approval. Off by default, in **Settings → AI Assistant**.
- Add **New chat** and **Chat history**. The last 20 chats are kept, encrypted on your device, and you can continue any of them. Turn saving off under **Memory**.
- AI replies are shorter and easier to scan, with status rows, tables, usage bars, callouts and steps.
- The assistant has two modes, **Ask** and **Agent**. Diagnose, Explain and Review are gone, and Ask covers all three.
- Add **Pinned keys** in **Customize shortcut keys**. Keep up to four keys or actions at the end of the terminal bar: any key, your own shortcuts, Paste, Find output, Snippets, AI Assistant and more.
- Buttons in the terminal bars sit closer together, leaving more room for tabs and keys.
- Monitor is less cluttered, with sections in one scrolling row and compact lists.
- Tablets get a full-height sidebar, or a slim rail in smaller windows.
- Add a new AI icon and new hermit crab artwork.
- After you save shortcut keys in this version, older versions can’t read that layout or restore a backup that includes it.

# Shelly 0.28.0 · A new logo

- Shelly has a new logo: a solid shell on bright purple, matching the hermit crab. It replaces the thin spiral on your home screen and throughout the app, and is easier to recognize at small sizes.
- With Android's themed icons, the shell takes your wallpaper colors as one clean shape.

# Shelly 0.27.1 · Cleanup

- Remove code that converted settings and shortcut layouts from much older versions, and the one-time widget cleanup from 0.27.0. Nothing changes in how the app works.

# Shelly 0.27.0 · Without home screen widgets

- Remove the Hosts, Server health and Open sessions widgets added in 0.26.0, along with **Settings → Widgets**. Any you placed disappear from your home screen after the update.
- Clear the readings, choices and scheduled checks the widgets saved. Hosts, keys, passwords and other settings stay as they are.

# Shelly 0.26.0 · Home screen widgets

- Add a **Hosts** widget: open a shell or Files on a saved host. Show all hosts, pinned hosts or one host.
- Add a **Server health** widget: CPU, memory and disk for one Linux server, with recent CPU history at the largest size. Refresh it with a tap, or turn on a check every 30 minutes or every hour.
- Add an **Open sessions** widget: see which shells are open and return to one.
- Widgets resize and follow your appearance and accent. Preview them in **Settings → Widgets**. They stay readable while Shelly is locked, but opening anything still needs your unlock.
- Background checks never accept a new server fingerprint or ask for a sign-in code.
- Forms, cards, lists and prompts now share the same margins and alignment across the app.
- Labels next to checkboxes in Backup & restore can be tapped too.

# Shelly 0.25.1 · Easier prompts and file selection

- Close, delete and run prompts are now a solid panel on the bottom edge, with large filled buttons in thumb reach.
- Long-press a file to select it, then tap others to download, copy, move, delete or change permissions together. Copies and moves never replace existing files, and an error names what finished.
- File tools is now a short menu: create, upload a folder, select files, and jump to favorites or recent folders.
- Sheets stay below the status bar and camera, and no longer show the screen through them.
- Transfer cards line up and show size, speed and time left at a glance. Errors stay in view.
- Fix File tools sometimes not opening after scrolling.
- Fix overlapping terminal text when Android uses a large font size.

# Shelly 0.25.0 · Dim theme, custom backgrounds and smoother navigation

- Fix tmux sessions failing to load in Sessions, and find tmux in common package manager locations.
- Add a softer **Dim** appearance. **Dark** remains pure black. **System** now uses Dim at night.
- App backgrounds can match your theme and accent, or use a color you choose. Adjust the pattern size of dots, contours and circuits. Existing backgrounds keep their original colors.
- Smoother navigation: tabs fade, pages slide, and backgrounds no longer redraw on every frame. Sessions stays responsive with many hosts, and the launch screen leads straight to Home.
- Sky is now the default accent for new installs.
- This release uses a new signing key, so it cannot install over 0.24.0 or earlier. Export a backup from **Settings → Backup & restore**, uninstall the old version, then install this one and restore.

# Shelly 0.24.0 · Meet Shelly

- Meet Shelly, a hermit crab with a purple spiral shell. Fourteen illustrations now appear in empty screens and status messages.
- A one-time welcome page introduces SSH, SFTP and server monitoring. Tap **Get started** to open Home. If you already have saved workspace data, Shelly skips the introduction.

# Shelly 0.23.1 · Home

- Align the Recent activity button with the Recent hosts heading on Home.

# Shelly 0.23.0 · Command history, recent connections and tmux

- Search command history by command or host, filter by source, and copy directly from a row. Clear only the matching entries after reviewing the count.
- Find recent connections by date, host, group, or tag. Filter by connected or pinned hosts and open files or command history directly. Removing a recent connection keeps the saved host and its credentials.
- Browse tmux sessions with window counts and attachment status. Attach in one tap, create a session, or confirm termination from its menu.

# Shelly 0.22.0 · Pixel and Classic icons

- Choose the new **Pixel** icons or the original **Classic** set in **Settings → Appearance → Icon style**. Shelly saves your choice independently of your theme.
- Space Grotesk headings, monospace labels and refreshed controls give Shelly a new look while keeping navigation and terminal text familiar.
- A little pixel shell greets you with different poses across screens. In the terminal it appears only while connecting.

# Shelly 0.21.3 · Keyboard lock

- **Keyboard lock:** a padlock button in the terminal shortcut bar stops the on-screen keyboard from opening when you tap the terminal, so you can scroll, select and read without it popping up. Shortcut keys and hardware keyboards keep working. Tap the padlock again, or the keyboard button, to unlock.

# Shelly 0.21.2 · Clearer restore

- **Backup & restore:** **Restore from a file** has its own **Backup passphrase** field. Restore no longer reads the export passphrase.
- When **Open backup** is unavailable, the screen names what to close first, such as "Close 1 terminal session first." It also warns when a passphrase is shorter than 12 characters.

# Shelly 0.21.1 · Cleaner workspace

- Removed the dark strips behind the bottom navigation, the Files connection bar and the terminal's top bar, so each bar sits on the page or terminal background.
- **Files:** **File tools** and **Shell here** now share the toolbar with search and sort, replacing the "Files" title. **New folder** moved into File tools.
- **AI Assistant:** opening it from a terminal attaches the visible output automatically. You can review or remove it before sending, or turn this off in **Settings → AI Assistant → Attach visible output**. Selected text still opens the review screen.
- Tapping **Diagnose**, **Explain** or **Review**, or picking a mode in the composer, writes that mode's question into the composer directly. A question you typed yourself is never replaced.
- With the connection bar at the **Bottom**, it now merges with the shortcut keys into one box. The expanded keys tray opens above it on the left.

# Shelly 0.21.0 · Local Linux

- **Local Linux:** an opt-in Alpine Linux 3.25 shell that runs on the device under PRoot, with no server and no root needed. Turn it on in **Settings → Local Linux**. The rootfs downloads only after you enable it, is checked against a pinned SHA-256, and **Remove** deletes it. Open it from **Home → This device**, install packages with `apk`, and close a tab to end its processes.
- **Local files:** browse, preview, edit, upload, download, rename, copy, chmod and delete files inside the local Linux system, using the same Files workspace as SFTP. **Shell here** opens a terminal in the current folder.
- **Simpler AI setup:** provider presets for OpenAI, Anthropic, OpenRouter, Groq and Ollama, with one card for the URL, key and model. **Fetch models** and **Test connection** sit side by side. Saved providers, per-host access and memory moved into **Advanced** sheets. The assistant has a cleaner welcome screen.
- **UI polish:** modernized Home, Sessions, Library, Settings and terminal surfaces.
- **Performance:** encrypted notes are cached in memory and the Keystore key handle is reused, cutting repeated decryption. Regexes on hot paths are no longer recompiled on every call.
- The APK bundles PRoot (GPL-2.0), libtalloc (LGPL-3.0) and libandroid-shmem (BSD-3). See `native/README.md` for sources and checksums.

# Shelly 0.20.0 · Session previews

- Each open SSH shell has a clipped read-only excerpt of its last rendered screen in Sessions. Resume and session options stay available. Files tabs remain compact.
- Terminal previews stay in memory and are not visible in Recents. Disable them in **Settings → Terminal appearance → Session previews**.
- Files keeps one labeled **Shell here** action. The expanded shortcut tray blends with the terminal scheme instead of drawing a dark full-width strip.

# Shelly 0.19.0 · Terminal controls

- Use **+ → New files tab**. The terminal no longer has a separate folder shortcut or Browse files menu item.
- Choose **Top** or **Bottom** in **Settings → Terminal appearance** only.
- Pinch zoom now updates the saved text size and the **⋮** menu. Both text controls start from the displayed size, including when you switch terminal tabs.
- The narrow four-column shortcut tray scrolls vertically again instead of paging. All shortcut keys, including the terminal arrows, remain available.

# Shelly 0.18.0 · Files tabs and terminal uploads

- The same connection strip switches between SSH shells and independent SFTP tabs. **+** creates either kind of tab, including multiple folders on one server.
- Matching connection and shortcut bar heights, and a narrower default shortcut grid with four rows per page. Other keys and customization remain available.
- Upload an Android-picker document to the current session’s server after reviewing the destination. A new private per-upload folder prevents overwrites. Progress, cancel and Copy remote path are available; no shell input is sent.
- The supplied build updates the 0.17.0 Terminal Preview in place, with the same signing certificate and package ID.

# Shelly 0.17.0 · Terminal layout

- Choose **Top** or **Bottom** for the connection bar in Settings or from an open terminal. The setting is saved, including in workspace backups. Changing it does not recreate the open terminal.
- Rounded connection controls, an evenly spaced shortcut strip, and a compact expanded keys grid. Narrow or short viewports keep keyboard access and can scroll the keys. The editor now previews the same key shapes.
- Rounded connection cards now show a safe SSH status panel and smaller SFTP rows. Terminal output is not shown on the overview.
- The isolated Terminal Preview keeps the assistant features from 0.16.0 and leaves older preview and release installs in place.

# Shelly 0.16.0 · Assistant workspace

- Choose Ask, Diagnose, Explain or Review in Library or in a terminal. Each mode has its own guidance and editable follow-up suggestions.
- Review exactly which messages will be sent. Choose how much chat history to include, with a cap on prior content. Requests remain bound to the selected provider. A stale preview cannot silently change the question.
- Try the sample backup log, identify a local clue and focus on error lines with reversible filtering. Common secrets are masked before sharing. Always double-check sensitive content.
- Redesigned assistant, composer and provider setup use the existing theme, accent and native controls. Test connection status is separate from saved settings.
- Support text-part arrays and multi-line events from compatible chat providers. Ignore unsupported action payloads.
- Added the separate `com.shelly.app.ai.preview` test channel. Existing release, debug and side-by-side preview identities are unchanged.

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
