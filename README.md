<div align="center">

<img src="docs/shelly-logo.svg" width="96" height="96" alt="Shelly logo">

# Shelly

**Your servers, in your pocket.**

A native Android SSH client with a tabbed terminal, SFTP files, server monitoring and SSH tunnels.

[![Latest release](https://img.shields.io/github/v/release/nullstacks/shelly?label=release&color=6240BB)](https://github.com/nullstacks/shelly/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-1B7734)
![Kotlin and Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-006398)
[![License: source-available](https://img.shields.io/badge/license-source--available-555E75)](LICENSE)

[**Download APK**](https://github.com/nullstacks/shelly/releases/latest) · [Website](https://nullstacks.github.io/shelly/) · [User guide](docs/GUIDE.md) · [Changelog](CHANGELOG.md) · [Privacy Policy](PRIVACY.md) · [Terms of Use](TERMS.md) · [Report a bug](https://github.com/nullstacks/shelly/issues/new/choose)

<br>

<img src="docs/images/home.webp" width="23%" alt="Home with quick connect, an open session and saved hosts">&nbsp;
<img src="docs/images/sessions.webp" width="23%" alt="Sessions with previews of two open shells">&nbsp;
<img src="docs/images/files.webp" width="23%" alt="Remote files in a grid">&nbsp;
<img src="docs/images/agents.webp" width="23%" alt="A coding agent asking to save an edit">

<img src="docs/images/monitor.webp" width="23%" alt="Monitor with CPU, memory, disk and network">&nbsp;
<img src="docs/images/assistant.webp" width="23%" alt="AI Assistant summing up a server’s health">&nbsp;
<img src="docs/images/automation.webp" width="23%" alt="Automation with a command library and runbook">&nbsp;
<img src="docs/images/tunnels.webp" width="23%" alt="SSH tunnels with a saved local tunnel">

<sub>These screenshots use sample data, the Sky accent and the Dotted grid background. Choose Light or Dim in Settings to match the appearance.</sub>

</div>

## New in 0.34.0

Tap an agent’s name to see the shells and agents working on each project. Follow a merge in **History**, then open **Branches** to see which pull requests passed their checks. For setup and shortcuts, see the [agent guide](docs/GUIDE.md#coding-agents).

<img src="docs/images/agent-sidebar.webp" width="30%" alt="Sessions grouped by project and branch">&nbsp;
<img src="docs/images/agent-history.webp" width="30%" alt="Commit graph showing a merged branch and uncommitted changes">&nbsp;
<img src="docs/images/agent-branches.webp" width="30%" alt="Local and remote branches with pull request checks">

**Tailscale** · [Find your servers](docs/GUIDE.md#tailscale) under **Library → Hosts → Connect your tailnet**. Browser SSH consoles no longer appear in the list.

## Features

| Feature | What you can do |
| --- | --- |
| **Terminal** | Several shells in tabs, background sessions, tmux, Mosh, a customizable shortcut bar with pinned keys, output search, 18 color schemes and four offline fonts. |
| **Files** | Browse, preview and edit over SFTP. Upload, download, copy, move or change permissions on many files at once. |
| **Monitor** | Live CPU, memory, disk and network, plus processes, services, journal, Docker and Podman on Linux servers. |
| **Automation** | Run reviewed commands and runbooks across the hosts you choose. |
| **Access** | Passwords, SSH keys, Tailscale, certificates, MFA, jump hosts, proxies, and local, remote or SOCKS tunnels. |
| **Local Linux** | An optional Alpine Linux shell on your phone. No server or root needed. |
| **Coding agents** | Run any coding agent in tmux or Herdr, full screen and with nothing else in view. Review changes, commit, browse the project and preview its web server. With Claude Code, Codex, OpenCode and Pi you can also chat, approve or decline, and see images, checklists and subagents. |
| **AI Assistant** | Optional, and off by default. Uses your own provider to answer questions about output. Turn on Agent mode and it can also run commands and edit files on one server, asking before it changes anything unless you choose otherwise. |

It also works on tablets, with light, dim and dark themes and your choice of accent and background.

## Get started

Already installed? Open **Settings → About Shelly → Check for updates**. Use **Download Update** to open the latest official APK on GitHub.

1. Download the APK from the [latest release](https://github.com/nullstacks/shelly/releases/latest) and open it on your phone.
2. On **Home**, tap **+** to save a host, or paste something like `ssh user@server.example -p 22` into **Quick connect**.
3. Sign in, and compare the server fingerprint with one from your administrator before you trust it.

The [user guide](docs/GUIDE.md) covers everything else.

> [!NOTE]
> Coming from 0.24.0 or earlier? Export a backup from **Settings → Backup & restore** and uninstall the old version first. The signing key changed in 0.25.0.

## Privacy and security

- **Direct connections.** Shelly connects straight to the servers you configure.
- **Encrypted on your device.** Passwords, private keys, API keys, snippets, command history and saved AI chats are protected by a key in Android Keystore.
- **You stay in control.** Lock the app with your fingerprint, face or screen lock, and block connections when a server's key changes.
- **Coding agents stay between you and your server.** Shelly reads their conversation over SSH and keeps it in memory only. Chat and approvals use a small script or plugin on the server that you turn on yourself. It opens no ports and needs no account. OpenCode keeps conversations in a database, so its plugin also saves a copy on the server that only you can read, and deletes it a day after you last use it.
- **AI only when you ask.** Nothing goes to an AI provider until you set one up and send a question or task. While an agent works, what it reads on the server goes to that provider too.

Found a vulnerability? Please follow the [security policy](SECURITY.md).

## Build from source

You need JDK 17 and Android SDK Platform 36.

```bash
git clone https://github.com/nullstacks/shelly.git
cd shelly
./gradlew :app:assembleDebug
```

The debug app installs next to the release version. See [building Shelly](docs/BUILDING.md) for tests, preview builds and signing.

## Contributing

Bug reports and ideas are welcome. Start with the [contributing guide](CONTRIBUTING.md) and [code of conduct](CODE_OF_CONDUCT.md). See also [accessibility](ACCESSIBILITY.md).

## License

Shelly is source-available, not open source. You can use it, read the code and build it for yourself. You need written permission to publish it on Google Play or any other store, or to distribute your own builds. See the [license](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).

Built with [Jetpack Compose](https://developer.android.com/compose), [JSch](https://github.com/mwiede/jsch) and [xterm.js](https://xtermjs.org).
