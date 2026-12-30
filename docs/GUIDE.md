# Shelly user guide

How to use each part of Shelly. New here? Start with [Get started](../README.md#get-started).

## Contents

- [Basics](#basics)
- [Home, Hosts and Library](#home-hosts-and-library)
- [Terminal and files](#terminal-and-files)
- [Moving between Files and the terminal](#moving-between-files-and-the-terminal)
- [Sessions](#sessions)
- [Recent activity and tmux](#recent-activity-and-tmux)
- [Terminal shortcuts](#terminal-shortcuts)
- [Monitor and terminal search](#monitor-and-terminal-search)
- [Automation, access and tunnels](#automation-access-and-tunnels)
- [Tailscale](#tailscale)
- [Local Linux](#local-linux)
- [Coding agents](#coding-agents)
- [AI Assistant](#ai-assistant)
- [System icons](#system-icons)
- [App backgrounds](#app-backgrounds)
- [Animations and transfers](#animations-and-transfers)
- [Tabs, tools and defaults](#tabs-tools-and-defaults)
- [About and updates](#about-and-updates)
- [Data and security](#data-and-security)

## Basics

- **Connect over SSH** with passwords, keys or Tailscale. Set up a jump host, SSH or Mosh, keepalives, a startup command, or agent forwarding per host under **Advanced** in the host form.
- **Test connection** in the host form signs in with the details you typed, before you save them.
- **Switch between live shells** with terminal tabs. Use **Terminal actions → Close session** to disconnect a shell.
- **Keep sessions running in the background.** Shelly shows a notification while shells stay connected after you leave the app. Tap **Disconnect all** there to end them, or turn this off in **Settings → Background sessions**. Fully stopping Shelly closes all sessions.
- **Lock the keyboard** with the padlock at the end of the shortcut bar. Tapping the terminal then scrolls and selects without opening the on-screen keyboard.
- **Use terminal shortcuts** for Tab, Ctrl, and the arrow keys. Open **More keys** for Esc, Alt, Home, End, Page Up, and Page Down. **Terminal actions** lets you change the text size, hide the shortcut row, and review multiline clipboard text before pasting.
- **Browse and transfer files** over SSH File Transfer Protocol (SFTP). Search the current folder, sort by name or size, hide dotfiles, and pull down to refresh. Tap a file to preview text, code, logs, or images without downloading it, and tap **Edit** to change a text file and save it straight back to the server. Open a file's menu to download, rename, copy its path, or delete it. Transfers show their progress and can be canceled.
- **Review your command history** in **Library → Command history**. Search by command or host and filter by host or source. Clearing history removes only matching entries after confirmation. Tap the copy icon to copy a command, save it as a snippet, or run it again from **Terminal actions → Run from history**. Shelly reads each command from the terminal screen when you press Enter, so completions and recalled commands are recorded as the shell ran them, and input the shell hides, such as passwords, is never saved. Start a command with a space to keep it out of history, or turn recording off in **Settings → Command history**.
- **Pin and duplicate hosts.** Pinned hosts appear at the top of **Home**. Duplicate a host to reuse its settings for a similar server.
- **Manage keys and commands** in the Library. Generate an Ed25519 key, import a private key, or install a public key on a server's `authorized_keys`, then switch the host to sign in with it. Review trusted fingerprints or save a command. Use **Terminal actions → Run a snippet** to find saved commands from the shell.
- **Customize the terminal** with 18 color schemes, adjustable text size, and four bundled fonts that work offline. Open **Settings → Terminal appearance**.

## Home, Hosts and Library

| Home | Library | Settings |
| --- | --- | --- |
| <img src="workspace/connections.png" width="240" alt="Quick connect, shortcuts, and sample hosts with an open session"> | <img src="workspace/library.png" width="240" alt="Library tiles for hosts, keys, snippets, and trusted fingerprints"> | <img src="workspace/settings.png" width="240" alt="App accent selector with Mint selected"> |

| Automation | Access and tunnels | Backup and restore |
| --- | --- | --- |
| <img src="workspace/automation.png" width="240" alt="Runbook editor and disk usage starter"> | <img src="workspace/access.png" width="240" alt="Mosh, interactive authentication and SSH proxy options"> | <img src="workspace/backup.png" width="240" alt="Passphrase and separate credential options"> |

[Tablet layout](workspace/tablet.png) · Screenshots use sample data.

- The rounded navigation bar shows how many shells are open. On tablets and wide windows it moves to the side. Use the folder icon beside a host to browse its files directly.
- In **Home**, paste a host address with the clipboard button, review it, then tap the arrow. The shortcuts below it open Hosts, Files, Snippets, and History. Closing a session here asks for confirmation.
- Choose **Browse files** from a host menu or from **Terminal actions** to go directly to that server in SFTP. Tap the terminal icon to open or resume that host’s shell. Tap the folder icon in the shell to return to your file.
- In **Hosts**, filter by **Pinned** or **Connected**, or search by group, tag, name, username, address, or port. When adding a host, open **Add an SSH key** or **Manage keys** and return with Back to keep the draft.
- Choose **Settings → Appearance** for System, Light, Dim or Dark. Dim uses soft charcoal; Dark uses pure black. System uses Dim when your phone is in dark mode. Choose a fixed app accent or use your Android wallpaper colors on Android 12 and newer. Terminal colors stay independent. See the [dark workspace](workspace/welcome-dark.png) and [server metrics](workspace/health-summary.png).

## Terminal and files

- **Long-press a file** to start selecting. Download, copy, move, delete or change permissions for the whole selection. **File tools** creates files and folders, uploads a folder and opens favorite or recent folders.
- **+ → New terminal / New files tab** from either workspace. Pick a host, then switch between SSH shells and file locations in the same connection strip. Two files tabs can browse different folders on the same host. Switching leaves their current folders, previews and drafts in memory.
- **Settings → Terminal appearance → Connection bar position** is where you choose **Top** or **Bottom**. The connection strip and collapsed key rail have matching heights.
- **…** opens a compact four-column tray. Scroll vertically to reach the other keys. Very short layouts use a scrollable menu to keep output visible.
- Pinch in or out to resize terminal text. Once you lift your fingers, the current size is saved and reflected in **⋮ → Text size** and **Settings → Terminal appearance**. The +/− text controls start at that size, and opening another terminal keeps it.
- The upload icon, pinned beside the keyboard button by default, opens Android’s document picker. Review the host and destination before approving. Shelly uses SFTP and stores the selected file in a new private `/tmp/shelly-…/` folder rather than replacing a remote file. The progress strip has a cancel button. When it finishes, **Copy remote path** gives you the path without typing into the terminal. Normal SSH uploads reuse the open authenticated session; a transport without an SFTP channel uses the saved host’s authenticated SSH connection.
- Temporary files are subject to the server’s own cleanup rules. A dropped connection can leave an incomplete temporary file. Shelly does not execute the uploaded file.

| 4 × 4 shortcut tray | Independent files tabs | Upload progress |
| --- | --- | --- |
| <img src="workspace/terminal-more-keys.png" width="240" alt="Compact vertically scrolling shortcut grid"> | <img src="workspace/parallel-files-tabs.png" width="240" alt="Independent report and log folders in the files workspace"> | <img src="workspace/terminal-uploading.png" width="240" alt="Progress and cancel for a selected file"> |

## Moving between Files and the terminal

<img src="workspace/open-files.png" width="240" alt="Open files and saved drafts on Home">

- Open **Files** and choose a host. Shelly keeps a separate file browser for each host, including the folder, filters, preview, scroll position and unsaved edits.
- Tap the **terminal** icon from a folder, preview or editor, run commands, then tap the **folder** icon in the shell to return. Use **File actions → Reload from server** to refresh a preview after changing a file elsewhere. **Jump to bottom** and **Jump to top** move through long previews.
- Choose **File actions → Minimize to Connections** to leave a file open. Resume it from **Home → Open files**. The close button there ends that file session and asks before discarding unsaved edits. Closing a shell leaves the file browser available.
- Sessions offers recovery for encrypted local drafts. Save important edits before quitting or changing a host. Recent keystrokes and open file tabs can be lost if Android stops the app.
- Long-press terminal output to select a word. Drag a handle to adjust the range and tap **Copy**. **Terminal actions → Select visible text** selects the current screen. For pasting, use **Terminal actions → Paste from clipboard**.

## Sessions

- **Sessions** shows up to seven rendered lines from the last visible screen of each open shell. This is a read-only last view, not live output from a hidden shell. Use **Resume** to work in the shell again. Files tabs stay in compact rows below it.
- Previews are held only in memory while the session is open. They do not capture keystrokes, open a connection, save a transcript, or share output with any model. The last viewed lines themselves can contain sensitive data: turn off **Settings → Terminal appearance → Session previews** when needed. Sessions previews are protected in Android Recents. On Android 8–12, the same protection also blocks screen capture while Sessions previews are enabled and shells are open.
- **Files** keeps the labeled **Shell here** action to open a shell in the current directory.

| Sessions · read-only snapshots | Files · Shell here |
| --- | --- |
| <img src="workspace/terminal-session-previews.png" width="240" alt="Two SSH cards with distinct terminal excerpts and a compact Files row"> | <img src="workspace/files-single-shell-action.png" width="240" alt="Files toolbar without a duplicate terminal action"> |

## Recent activity and tmux

Open **Recent connections** from Home or Library. Each saved host appears once under the date of its last connection. Search by host, address, group, or tag, or filter by **Connected** and **Pinned**. Tap a host to open its shell or use the folder button to browse files. The row menu opens command history for that host, changes its pin, or removes its last connection time. Clearing recents keeps saved hosts, credentials, command history, and open sessions.

In **Sessions**, expand **tmux** on a remote host. Each row shows the window count and whether a client is attached. Tap the row to attach, or choose **New session** and enter a name. To leave processes running, press Ctrl+B, then D. To stop a session, open its row menu and confirm **Terminate**.

| Recent activity | tmux sessions |
| --- | --- |
| <img src="workspace/recent-light.png" width="280" alt="Hosts grouped by last connection date"> | <img src="workspace/tmux-dark.png" width="280" alt="Attached and detached tmux sessions with window counts"> |

## Terminal shortcuts

Open **More keys (•••) → Customize shortcut keys** in the terminal. You can also open the editor in **Sessions** or **Settings → Features & navigation → Shortcuts**. Hold a key and drag it to its new position, or use its menu to move it. The first keys appear first on narrow screens. Drop a key in **Available** to hide it.

**Pinned keys** stay visible at the end of the bar while the other keys scroll. Lock keyboard, Upload file and Keyboard are pinned at first. You can pin up to four: any key, your own shortcuts, or **Paste**, **Find output**, **Snippets** and **AI Assistant**. If you unpin Lock keyboard, Upload file or Keyboard, it moves to the terminal’s **⋮** menu so you can still reach it.

**New shortcut** lets you add a Ctrl or Alt combination, a special key, single-line text or a saved snippet. Text inserts without Enter. Snippets open for review, including any variables. Key combinations take effect immediately. Tap **Save** to apply the layout to all hosts. Reset restores the original pinned keys and keeps custom shortcuts in Available.

| Shortcut order | Create a shortcut | Tunnel profiles |
| --- | --- | --- |
| <img src="workspace/shortcut-editor.png" width="240" alt="Drag handles, pinned keys and a preview of the bar"> | <img src="workspace/new-shortcut.png" width="240" alt="An Interrupt key for Ctrl+C"> | <img src="workspace/tunnels.png" width="240" alt="Saved tunnel with port direction, state and Start button"> |

## Monitor and terminal search

| Health | Processes | Services |
| --- | --- | --- |
| <img src="workspace/monitor-health.png" width="240" alt="CPU, memory, disk and network tiles above the history chart"> | <img src="workspace/monitor-processes.png" width="240" alt="Process usage and filters"> | <img src="workspace/monitor-services.png" width="240" alt="Service status, actions and logs"> |

Choose a saved host, then open **Health**, **Processes**, **Services**, **Journal**, **Docker** or **Podman**. The clock menu sets the refresh interval. While paused, tap refresh for a single reading. Use a service or container’s **Logs** button to inspect that target. Open the row menu to review an action before confirming it.

**Health** shows current usage, a chart of the last 5 minutes, system details and each CPU core. Switch the chart between **Resources** and **Network**. Shelly records history only while Health is open and clears it when the app closes. Services counts running services against running and failed ones. Tap **View all** for every reading.

In a terminal, choose **Find output** or search the selected text. The counter shows your position. The arrows cycle through exact matches, including matches across wrapped rows.

## Automation, access and tunnels

In **Library → Automation**, try **Disk usage**, then **Choose targets**. Check the command and hosts before running a step. Results show each host’s output. Production hosts require an extra review. Stopping a batch may leave remote work running.

In **Library → Access & tunnels**, choose a host and save the connection options before testing SSH. Open **Tunnels** to create or start a profile. Local and SOCKS profiles listen on the phone. Remote profiles ask the SSH host to listen. Check the server policy and who can reach the service before starting. Tap the info icon on either tool for its walkthrough.

## Tailscale

Shelly signs in over your tailnet but does not include a VPN. Keep the Tailscale app connected on your phone.

1. On a Linux server, or a Mac with the open source Tailscale version, run `tailscale set --ssh`.
2. In a host, choose **Tailscale** under **Authentication**. Use port 22 and the server's 100.x address or tailnet name.
3. If your tailnet uses check mode, tap the button in **Approve sign-in**, approve the login in your browser and return to Shelly. It waits up to three minutes.

### Find devices with an API key

Open **Library → Hosts → Connect your tailnet**. Paste an API access token from the Tailscale admin console, enter the SSH username on your server, then tap **Connect**. For example, to reach Ubuntu in WSL, enter your Ubuntu username. Keep the distribution running while you connect.

Under **On your tailnet**, tap **Connect** to save a host and open a session. **Set up** opens the host form for devices that need a key or password. Shelly hides phones, tablets, TVs, browser SSH consoles and devices that block incoming connections. Offline servers stay visible.

The API key can do whatever your Tailscale account can do, so treat it like a password. Shelly uses it only to list devices, stores it encrypted and includes it in a backup only if you include API keys. **Disconnect tailnet** removes it from the phone. To stop it working everywhere, revoke it in the admin console.

| Connect your tailnet | Choose a server |
| --- | --- |
| <img src="images/tailnet-connect.webp" width="240" alt="Tailnet setup with a masked API key and SSH username"> | <img src="images/tailnet.webp" width="240" alt="A Windows host that needs setup and a Linux host ready to connect"> |

## Local Linux

Turn on **Settings → Local Linux** to run a real Alpine Linux shell on the device, with no server and no root access needed. It's off by default. Shelly downloads the official Alpine 3.25 minirootfs (a few megabytes) only after you enable it, checks its SHA-256 and unpacks it into private app storage. It runs under PRoot.

- **Home → This device** opens a terminal. Use `apk add` to install packages such as `python3`, `git`, `htop` or `openssh-client`.
- **Files** works on the local system the same way it works over SFTP: browse, preview, edit, upload, download, rename, copy, chmod and delete. **Shell here** opens a terminal in the current folder.
- Linux runs inside the app sandbox as an unprivileged process. It doesn't have systemd, a kernel of its own, or access to other apps' data. Some `/proc` files are emulated so tools like `htop` still work.
- **Remove** deletes the whole rootfs and everything you installed into it. Closing a tab ends its Linux processes.

## Coding agents

| Chat | Terminal | Changes |
| --- | --- | --- |
| <img src="workspace/agent-chat.png" width="240" alt="A coding agent with a report, a return summary and held messages"> | <img src="workspace/agent-terminal.png" width="240" alt="A coding agent filling the terminal, with one bar of keys below"> | <img src="workspace/agent-changes.png" width="240" alt="The changes an agent made, shown as a diff"> |

Shelly can follow coding agents that run in tmux or [Herdr](https://github.com/herdrdev/herdr) (the terminal version) on a Linux or macOS host. Open **Sessions → Agents** and tap **+**. Choose a host, a folder and an agent. Agents you started yourself in either one appear in the list too, once you have used **Find running agents** on that host.

The session stays on the host, so you can carry on at your computer at any time.

### Which agents work

Every coding agent that runs in a terminal works. The list shows the ones installed on the host.

- **Claude Code, Codex, OpenCode and Pi** have a **Chat** view as well as **Terminal**. Both show the same session.
- **Hermes, Gemini, Cursor, Copilot, Qwen, Kimi, Crush, Kilo, Amp, Goose, Aider and others** have the terminal view, with the same files, changes and web preview.
- **Add another agent** adds any other one. Give it a name and the command you would type, such as `my-agent --fast`. It is saved on the phone and works on every host. Tap the pencil to change or remove it.

### tmux or Herdr

If a host has both, **New agent** asks which one to use under **Run in**, and remembers it for that host. Each card in the list says **tmux** or **Herdr**. Agents in Herdr work like the ones in tmux, with a few differences:

- Shelly starts Herdr in the background if it isn't running. A new agent opens in the folder's Herdr workspace, as a new tab.
- Shelly shows only the agent, without Herdr's sidebar. While it is open on your phone, that pane has your phone's size on your computer too.
- Herdr also tells Shelly when an agent without a chat view is working, done or needs you, so alerts work for those too.
- If the list says **Update Herdr to use it here**, the host has an older version. Shelly was tested with Herdr 0.9.5.

### Terminal view

Shelly starts each agent in its full-screen mode where it has one, and shows only the agent: no login text, no shell prompt and no tmux bar. It does this when it starts the agent, and never changes the agent's own settings. An agent that you started yourself keeps the mode it has until Shelly starts it again.

- Tap the terminal or the keyboard button and type. What you type goes straight to the agent, so its own `/` commands and `@` files work.
- One bar holds everything: the agent's logo, **More keys**, your shortcut keys, the microphone, the keyboard button and **Enter**. While Shelly can see that the agent works, **Enter** becomes **Stop**, and the keyboard's own Enter still sends what you typed.
- To change the keys, open **More keys (•••) → Customize shortcut keys**. Agents have their own layout, so your shells keep theirs. Until you save one, agents use your shell keys. For a key that switches the agent's mode, add a **New shortcut** with the special key **Shift+Tab**.
- The logo opens **Chat**. Without a chat, it opens photos, files and snippets. With one, those are in **More → Attach**.
- Files are uploaded to a temporary folder on the host, and their path is typed for you. Dictated text, snippets and comments are typed too. None of them presses Enter.
- Swipe to scroll the conversation. It follows your finger, and a quick swipe glides on for a moment. Agents that don't read the mouse stop when you lift your finger.
- If an agent takes long to start, tap **Show terminal** to see what it says.
- The tmux bar is hidden only while your phone is the only one looking at the session. It comes back when you leave or when a computer joins. It stays if the session has its own `status` or `mouse` setting, or if tmux is too old to undo the change.
- Gemini CLI has no start option for full screen. To turn it on, type `/settings` in Gemini and choose the alternate screen buffer.
- If a computer takes over the session, for example with `tmux attach -d` or `herdr terminal attach --takeover`, tap **Open again**.

### Chat and approvals

Claude Code, Codex, OpenCode and Pi can also show a chat view, and ask for your answer on your phone. Turn this on for each agent in the host's options, under **Chat and approvals**. Shelly shows every change before it makes it. **Turn off** removes only what Shelly added, and leaves any file you changed since. Agents missing from the host show **Not installed**.

| Agent | What Shelly adds | After turning it on | What the phone can answer |
| --- | --- | --- | --- |
| **Claude Code** | Hooks in `settings.json` | Restart it | Approvals, questions and plans |
| **Codex** | Hooks in `hooks.json` | Restart it, then trust the hooks once in its own menu | Approvals |
| **OpenCode** 1.18.29 or later | A plugin | Restart it | Approvals and questions |
| **Pi** | An extension | Send `/reload` | Prompts from extensions |

Pi runs tools without asking unless you install an extension that asks. Shelly doesn't change that.

OpenCode keeps conversations in a database, so its plugin writes a copy of recent messages to `~/.shelly/run/chat` on the host. Only you can read it. It is deleted a day after you last use it, or when you turn the agent off.

The chat shows images, checklists and the agent's subagents. Tap an image to zoom or share it. Images on the web load only when you tap them. Tap **Open its conversation**, or the **agents** button under the header, to read what a subagent did. Start a message with `!` to run a command yourself.

- **Allow once** and **Decline** answer the request. **Decline with a note** tells the agent what to do instead. Some agents also offer **Always allow** or **Allow for this session**, with the rule when there is one. Shelly leaves these out for risky commands.
- If you answer in the terminal, the card closes. For Codex, tap **Answer in terminal** to return the prompt to Codex without granting permission.

#### Chat controls

Tap the sliders beside the message box to open **Chat controls**.

- To set aside a text message, type it and tap **Hold current draft**. In **Up next**, tap a message to edit it, **…** to move it up or remove it, or its blue arrow to send it now. These drafts stay in memory on this phone for this conversation. Closing the app can clear them. The normal send arrow still delivers a message directly to the agent, which handles its own queue.
- While the agent is idle, open its model or reasoning controls in Terminal. The commands available depend on the agent and version. With Codex or Claude Code, choose **Fork conversation** and confirm to try a different direction. Both conversations use the same project files.
- Tap a project file listed under a reply to open it in Files. The file menu includes **Download**. For small Markdown reports, use **Preview Markdown** and **Show source** to switch views.
- When you return, **Since you left** counts new replies, completed steps and edited files. Tap the summary to jump to the first update. Shelly saves a fingerprint of the previous position. If that position is missing from the recent conversation, Shelly skips the summary.

| Chat controls | Edit a follow-up | Preview Markdown |
| --- | --- | --- |
| <img src="images/chat-controls.webp" width="240" alt="Model and fork controls above two held messages"> | <img src="images/chat-edit.webp" width="240" alt="Editing a follow-up before sending it"> | <img src="images/chat-report.webp" width="240" alt="A Markdown report opened from a chat reply"> |

#### Leave an approval overnight

New Codex and Claude Code setups keep requests on the host even if your phone disconnects. For an existing setup, open **Chat and approvals** in host setup, choose the offline approvals update for your agent, review and save the changes, then restart the agent and trust the updated hooks if prompted.

Leave the host awake and the agent running in tmux or Herdr. Reconnect to the same session in the morning to review the command. While disconnected, Shelly cannot send you new alerts. Shelly configures a seven-day hook timeout. The agent can end the request sooner if the task stops, the session closes or the agent enforces its own limit. No command is automatically approved.

### When an agent ends

The session stays open. **Use shell** gives you its shell in the same folder, and **Resume** continues the conversation. Agents that can't do that show **Start again**. If the session was closed too, **Start again** opens a new one in the same folder.

### Cards and the sidebar

Each card in **Sessions → Agents** names the task, the host, the project and, when Shelly knows it, the model. When an agent asks to do something ordinary, answer with **Approve** or **Deny** on the card. Questions, plans, risky commands and anything on a production host show **Review** instead.

In an agent, tap its name to open the sidebar. It groups agents and shells by project, with the branch, commits to push or pull, and `*` for uncommitted changes. Agents that need you come first. Tap a project to fold it. Hold an agent, there or in the list, to pin, rename or end it.

### The message box in Chat

Type `/` for commands and `@` for project files. **+** adds photos, files, terminal output or a snippet. Files are uploaded to a temporary folder on the host. While an agent works, a message you send is queued, and with an empty draft the button becomes **Stop**.

The microphone types what you say into the draft. It never sends it. Shelly uses offline speech recognition when your phone has it for your language. Otherwise it asks first, because the phone's speech service may process audio online.

### Files, changes and web preview

The changes button opens the project. The four icons at the bottom switch between its pages. **Files** is a file tree. **Changes** shows the diff, where you can stage, discard, commit and push. Tap a line, and a second one for a range, then **Comment** to quote it in your message, or in the terminal if that is open. **History** draws commits as a graph, with each branch in its own lane. Work that isn't committed yet is the ring at the top. Tap a commit to see its changes.

**Branches** lists local branches, open pull requests and branches that exist only on the remote. Tap a branch to see its history. **↑** counts commits to push and **↓** commits to pull, as of the host's last fetch. Shelly doesn't fetch or switch branches, because an agent may be working in the folder.

Pull requests and their checks come from [GitHub's `gh` tool](https://cli.github.com) on the host. Install it there and run `gh auth login`. Shelly doesn't store a GitHub login. Tap a pull request to open it in your browser.

| Project sidebar | History | Branches |
| --- | --- | --- |
| <img src="images/agent-sidebar.webp" width="240" alt="Agents and shells grouped by project"> | <img src="images/agent-history.webp" width="240" alt="A merge in the commit graph"> | <img src="images/agent-branches.webp" width="240" alt="Local and remote branches and open pull requests"> |

**More → Web preview** opens a development server that runs on the host, through the SSH connection. The page fills the screen, with **Back**, **Add to chat**, **Reload**, **Open in browser** and **Close** floating over it. **Add to chat** puts a picture of the page and its address in your message, or types them in the terminal if that is open. It doesn't send them. Hold the compass to copy the page's address.

### Alerts

Turn on **Agent alerts** at the end of the Agents list to hear when an agent needs you or finishes. Shelly has no server of its own, so alerts arrive only while it stays connected in the background. If Android closes Shelly, they stop until you open it again. On Android 12 and later, ordinary requests can be answered from the notification after you unlock. Risky ones, and any on a production host, have to be opened first.

While Shelly is on screen, the alert is a card at the top instead. A question stays until you answer or swipe it up, and "finished" leaves after five seconds. There is no card for the agent you are looking at, or while the Agents list is open.

To hide all of this, open **Settings → Features & navigation** and turn off **Agents**.

## AI Assistant

| Provider settings | Library chat | Example reply |
| --- | --- | --- |
| <img src="workspace/provider.png" width="240" alt="Base URL, API key, model ID and connection controls"> | <img src="workspace/assistant.png" width="240" alt="Starter questions and a sample log"> | <img src="workspace/answer.png" width="240" alt="Example reply with a shell command, copy and bookmark buttons"> |

AI is off by default and uses your own provider account. To set it up, open **Settings → AI Assistant**.

1. Enable the assistant and pick a provider: **OpenAI**, **Anthropic**, **OpenRouter**, **Groq**, **Ollama** or **Custom**. A preset fills in the base URL. Custom accepts any endpoint that supports OpenAI Chat Completions; Shelly preserves the path prefix and adds `/v1` if omitted. HTTP works only on the Android device’s own loopback address. Saved providers, per-host access and memory are under **Advanced**.
2. Enter a bearer API key if your provider requires one. Tap **Fetch models** to search the result of `GET /v1/models`, or enter a chat model ID directly.
3. Tap **Test connection** to send a short request to `POST /v1/chat/completions`. Provider charges may apply. If the server does not support streaming, turn off **Stream responses**. Add any custom instructions, then tap **Save**.
4. Ask a question in **Library → AI Assistant**, or tap the brain icon in a terminal. In a terminal, the visible output is attached automatically; tap **Attached output** to check it or ✕ to remove it, or turn off **Attach visible output** in settings. Starters such as **Why did this fail?** and **Is this safe to run?** write a question into the composer. If you select terminal text first, the assistant opens **Review output** with that selection, even when the keyboard closes. Review up to 12,000 characters, remove secrets and tap **Attach**. You can also use **+** to choose selected text or visible output. Only **Send** shares the reviewed text with the provider.
5. Copy a code block or bookmark it as an encrypted snippet. In a connected terminal, **Insert** shows a confirmation for a single line. Check the active prompt first. Shelly pastes the text without pressing Enter. Multiline scripts are available to copy or save.
6. To run a single line in one tap, enable **Settings → AI Assistant → Show Run button** and tap **Save**. This is off by default. **Run** sends the command and Enter immediately to the connected terminal, without confirmation. Check the full command, active host and prompt first. Any input already at the prompt may be submitted along with the command. If command history is enabled, these entries are labeled **AI**.

**Ask** answers questions about errors, commands and logs. It never reads or runs anything on a host. **Agent** can, and is described below. Switching between them in a chat that has messages starts a new one, and the old chat stays in history. Replies are kept short and can include status rows, tables, callouts and code blocks. Links show their address but can’t be tapped. Follow-up chips only fill the input. Edit or discard them freely.

**Context** shows the outgoing text, model and endpoint. Expand **System instructions** to inspect the prompt. Choose **None**, **Last only**, or the configured number of recent exchanges. Only completed exchanges are used; older messages are bounded to 8,000 characters each and 24,000 in total. Shortening triggers review. Retrying asks for a new confirmation, with no more history than before. The prior attachments themselves are excluded from follow-ups; earlier answers can still quote them.

Sensitive patterns such as common tokens, authorization headers and private key blocks are masked locally. This is a best-effort filter: inspect your text manually, including filenames and private addresses. Shelly does not add the on-device clue to the request. The API credential is sent separately to authenticate to the selected endpoint and is never shown in the request preview.

Each terminal session has its own conversation. The provider receives your instructions, question, up to six earlier exchanges from that chat, and the attached output. In a terminal the visible output is attached for you unless you remove it or turn that off. Retrying resends that attachment. Follow-ups can include details quoted in prior replies. Shelly never attaches SSH credentials or command history. In **Ask**, nothing is read or run on a host. Closing a session, changing the provider or turning off AI stops replies and closes the chat, but keeps it in history. **Clear conversations** also deletes the history. The provider may retain its own records.

| Formatted reply | Chat history | Agent approval |
| --- | --- | --- |
| <img src="workspace/reply.png" width="240" alt="Status rows, a usage table with bars and a list of programs"> | <img src="workspace/chat-history.png" width="240" alt="Saved chats with their host, mode and time"> | <img src="workspace/agent-approval.png" width="240" alt="The agent asking before it runs a command that deletes files"> |

### Chat history

Tap **New chat** to start again. The old chat stays in **Chat history**. In **Library → AI Assistant** the list has every saved chat, including those from terminals and Monitor. In a terminal, open the chat’s menu to see that host’s chats. Tap one to continue it. If it’s still open in a terminal, you see the same live chat.

- Shelly keeps the last 20 chats, encrypted on this device with likely secrets masked. They aren’t included in backups.
- Attached output and the file contents behind **Revert this edit** aren’t saved. A question that had an attachment can’t be regenerated later, and older edits can’t be reverted from a reopened chat.
- A reopened agent chat starts at **Ask** and waits for you.
- Continuing a chat sends its earlier messages to your current provider. Shelly tells you if that has changed.
- Delete one chat or all of them from the list. Deleting a host deletes its chats. To stop saving, turn off **AI settings → Memory → Save chat history**. **Clear idle chats** also deletes them from history.

### Agent mode

The agent works on one host at a time. It looks around, decides the next step, runs commands, edits files and checks the result. It’s off by default. Turn on **Settings → AI Assistant → Agent mode** and tap **Save**, then choose **Agent** in the mode menu. In a terminal or Monitor it uses the current host. In Library, choose a host first. Your model must support tool calls.

| Level | Known read-only commands | Changes and edits | Destructive or unclear scripts |
| --- | --- | --- | --- |
| **Read only** | Run | Blocked | Blocked |
| **Ask** (default) | Run | Ask first | Ask first, with a warning |
| **Auto** | Run | Run | Ask first, with a warning |

- Files that are likely to hold passwords or keys, such as `.env` and private keys, always ask first. Production hosts can’t use **Auto**. Hosts set to **Review only** are limited to **Read only**, and hosts set to **Off** have no agent. Each new chat starts at **Ask**.
- An approval shows the host, folder and full command, or the changed lines of a file. Choose **Allow once**, **Edit** or **Decline**, with an optional note. **Revert this edit** undoes an edit until you clear the chat, if the file hasn’t changed since.
- Commands run on a separate background connection. The agent can read the open terminal but never types in it. It can’t answer prompts or enter passwords, so `sudo` works only where no password is needed.
- **Stop** closes the connection, but a command that has already started may keep running on the host. The agent pauses after 30 steps, or when the same step fails three times. Tap **Continue** to go on.
- Closing the sheet doesn’t stop a run. Closing the terminal tab does. Without an open terminal, Android may stop a run while Shelly is in the background. A run never resumes on its own.

Everything the agent reads goes to your provider, with likely secrets masked as described above. It sends several requests per task, so it uses more tokens than chat. The approval rules are a guardrail, not a sandbox: a command that looks harmless can still have side effects. Use **Read only** on hosts that matter. If command history is on, its commands are labeled **AI**.

### Try a sample log

| Pick a starter | Inspect the request | Read a diagnosis |
| --- | --- | --- |
| <img src="workspace/assistant-dark.png" width="240" alt="Assistant starters in the dim theme"> | <img src="workspace/context-dark.png" width="240" alt="Request preview with history options and a masked test token"> | <img src="workspace/diagnosis-dark.png" width="240" alt="Example diagnostic reply from a test provider"> |

Open **Library → AI Assistant → Try a sample log**. Shelly highlights a possible cause locally. **Focus errors** keeps the relevant lines with their neighbors. **Restore lines** undoes the selection. **Attach** prepares a draft, not a request. Open **Context** to check the destination, instructions and included messages. **Send** contacts the selected model; only that provider determines the actual response. The screenshots use sample data and a mock provider.

## System icons

Select an operating system under **Edit host → System** or choose **Automatic** for identification after the next trusted SSH sign-in. The app never downloads icons from a server.

| Operating systems | Files | Host editor |
| --- | --- | --- |
| <img src="redesign/systems-light.png" width="240" alt="Host operating system logos"> | <img src="redesign/file-art-dark.png" width="240" alt="File and folder artwork"> | <img src="redesign/system-picker.png" width="240" alt="Operating system selector"> |

## App backgrounds

Choose **Settings → Appearance → App background** to switch between Default, Ambient mesh, Aurora glow, Dotted grid, Topographic lines and Circuit pattern. Tap a tile to apply it, use the slider to adjust its intensity, then tap the expand icon to see it full screen. **Color** can match the theme and accent, keep the original artwork colors, or use one of six fixed colors. Dots, contours and circuits also have a **Pattern size**. The backgrounds adapt to every appearance. Terminal colors and file previews stay independent.

| Dark appearance | Light appearance | Aurora glow on Home |
| --- | --- | --- |
| <img src="workspace/background-picker.png" width="240" alt="The six backgrounds with Ambient mesh selected"> | <img src="workspace/background-picker-light.png" width="240" alt="Circuit pattern selected with intensity controls"> | <img src="workspace/home-aurora.png" width="240" alt="Warm gradient around the Home heading and rounded navigation"> |

## Animations and transfers

Open **Settings → General → Animation speed** to choose **Off**, **Fast**, **Smooth** or **Relaxed**. The sample bar moves at the speed you choose, as the highlight in every navigation bar does. The preference applies across the Compose interface and respects Android's animation scale. Off also stops the terminal cursor from blinking.

In Files, tap **Parent folder** or use Android Back to go up one level. Tap a folder in the path to jump straight to it. The down chevron leaves the workspace. Returning to a folder restores your reading position when possible. If a transfer starts while you’re browsing farther down the list, tap **View** to reach the transfer cards.

Drag the scrollbar at the right edge of a text preview to move through long files. Transfer cards show the active file, speed, and progress. When the file size is available, the card also shows the percentage and estimated time remaining.

| Animation settings | Transfers | File preview |
| --- | --- | --- |
| <img src="workspace/app-motion.png" width="240" alt="Animation speed in General settings"> | <img src="workspace/transfer-cards.png" width="240" alt="An upload and a paused download"> | <img src="workspace/code-preview.png" width="240" alt="Python file with a draggable scrollbar"> |

## Tabs, tools and defaults

Open **Settings → Features & navigation** to choose the tabs, tools and shortcuts you use. You can hide Monitor, Sessions and Library individually. The bar and tablet sidebar update immediately. Home and Settings always stay available. Hiding a feature preserves its data.

| Features | Shortcuts | Tool defaults |
| --- | --- | --- |
| <img src="workspace/features.png" width="240" alt="Monitor turned off with four tabs remaining"> | <img src="workspace/shortcuts.png" width="240" alt="Home and terminal shortcuts"> | <img src="workspace/tool-defaults.png" width="240" alt="Paused, read-only Monitor and Automation preferences"> |

Use **Defaults** to configure Monitor, Automation and SSH tunnels. Turn a tool on in **Features** to see its defaults. Read-only Monitor removes server action menus within Monitor. Automation still requires review. Tunnel profiles keep their original type. The reset button on this page restores feature settings only.

## About and updates

Open **Settings → About Shelly** to see the installed version. Tap **Check for updates** to ask GitHub for the latest stable release. Shelly compares versions locally and only checks when you ask. If the check fails, try again later or open **Download Update** directly.

**Download Update** opens the [latest GitHub release](https://github.com/nullstacks/shelly/releases/latest) in your browser. Download the APK and open it to let Android confirm installation. For 0.25.0 and later, install over your existing copy to keep its data. If you have 0.24.0 or earlier, export and verify an encrypted backup before uninstalling the old app. The signing key changed in 0.25.0. See the [security policy](../SECURITY.md) for the official signing fingerprint.

The same menu links to the guide, [changelog](../CHANGELOG.md), [Privacy Policy](../PRIVACY.md) and [Terms of Use](../TERMS.md).

## Data and security

Shelly connects directly to the servers you configure and stores host profiles, fingerprints, and preferences on your device. It encrypts passwords, private keys, passphrases, AI and Tailscale API keys, snippets, command history, and saved AI chats with a key backed by Android Keystore. Changing providers removes the old API key when you save. Disabling AI keeps the key available for later use unless you choose **Remove saved key**. You can require device authentication to unlock the app and enable strict host key checking to reject changed fingerprints.
