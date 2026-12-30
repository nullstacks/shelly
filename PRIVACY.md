# Privacy Policy

Effective December 30, 2026. This policy covers the Shelly Android app and its [website](https://nullstacks.github.io/shelly/). Pushkar maintains Shelly. You can use the app without creating a Shelly account. Shelly does not include advertising or analytics SDKs.

## On your device

Shelly stores host profiles, fingerprints and preferences on your device. It encrypts saved passwords, private keys, passphrases, provider and Tailscale API keys, snippets, command history and saved AI chats using a key protected by Android Keystore. You can turn off command history and require device authentication in Settings.

Held follow-ups stay in memory until sent, removed or cleared when the app closes. To show **Since you left**, Shelly saves an encrypted fingerprint of your position in the conversation on this device.

Recent folder listings, small text previews and Git history may appear from memory while Shelly checks your host. These snapshots expire for display after 30 seconds. Sessions, terminals, local Linux files and drafts can contain sensitive information. If you enable alerts, project names and requests can appear in notifications. Use Android’s notification controls to manage lock screen visibility.

## Connections and optional services

- **SSH, SFTP, Mosh and tunnels.** Your device contacts the hosts, proxies and jump servers you configure. Those systems can log connections and actions. Commands and files go to the destinations you choose.
- **Agents and AI.** Remote agents run on your host. Their helpers can store activity, pending requests and settings there. A pending approval can stay on the host while your phone is disconnected. The AI Assistant sends prompts and selected context to the provider you configure. Agent tasks may include commands, files and results. Review provider settings and avoid sending secrets.
- **Pull requests.** To show pull requests and checks, Shelly runs the GitHub CLI on your SSH host. The CLI contacts GitHub using the account configured on that host. Shelly does not store that GitHub login.
- **Tailscale and Local Linux.** Device discovery uses your API key to request devices from Tailscale. Installing Alpine Linux downloads files from Alpine’s distribution servers.
- **Device features.** Camera, file picker and speech input features use Android or the apps you select. A speech recognition provider may process audio remotely. Files you attach can be sent to the selected host or provider.

These services handle requests under their own policies. Network requests can reveal your IP address, request time and client information to the service receiving them.

## Updates and website

When you tap **Check for updates**, Shelly requests the latest public release from GitHub and compares versions on your device. The request contains no saved hosts, keys, commands or chat content. Download and documentation links open in your browser.

GitHub Pages hosts this site and [logs visitor IP addresses](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages). Documentation pages may fetch current files and release information from GitHub. Your browser may cache public release data in local storage. The APK checker calculates the checksum locally. See the [GitHub General Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

## Retention and deletion

Saved app data remains until removed, replaced or cleared. You can remove saved hosts and keys, clear history and delete chats in the app. Clearing app storage or uninstalling Shelly removes local app data and can permanently disconnect you from saved credentials. Keep a recoverable backup before doing so.

Exported backups and downloads remain wherever you saved them. Delete those copies separately. Clear site data in your browser to remove cached release information. Removing the app does not erase remote logs, agent files, provider records or public GitHub posts. Contact the relevant operator about those records.

## Questions and changes

For general questions, use [GitHub Issues](https://github.com/nullstacks/shelly/issues). Issues are public. Leave out personal details and connection information. Use [private reporting](https://github.com/nullstacks/shelly/security/advisories/new) for vulnerabilities. Updates to this policy will appear here with a revised effective date.
