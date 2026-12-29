# Local verification for Shelly Preview 11

## File manager and navigation

In Settings → General → Animations, select Fast (56% duration), Smooth (default), or Off for Compose animations. The preference is stored with the other appearance settings. Main tabs crossfade. Smooth uses a 140 ms tab entrance, a 250 ms detail slide and a 240 ms sheet entrance. Off also disables terminal cursor blinking. Detail screens reverse direction on Back.

While viewing a text file, drag the right edge to move through the document. The thumb reflects the visible lines, including partially wrapped lines. The File actions menu still offers jumps to the top and bottom.

Transfer cards use the current file for progress during folder transfers. The percentage, total size and estimated time appear only when the source provides a size. Pause and Resume control an active transfer. Retry restarts it. Check the remote destination before retrying an interrupted write.

## Remote responsiveness

Open two SSH tabs to the same trusted host. Each tab gets its own shell and can reuse the authenticated connection while the other stays open. Close the first and confirm the second still accepts input. Reconnects use fresh connections. A server that rejects an additional shell channel can trigger a new connection before any startup command is sent.

Open a remote folder, enter a subfolder, then go back within 30 seconds. Check that the previous listing appears while Shelly checks the server. Reopen a small text file and verify editing stays disabled during the check. Repeat after changing the remote file externally. On a Git project, reopen history and switch branches. Check that branch changes refresh the expanded tree and a rename refreshes both parent folders.

The in-memory snapshots are eligible for display for 30 seconds. Limits are 16 folder entries of up to 512 files each, eight text samples of up to 128 KiB each and six Git histories. Backgrounding the activity or changing the network clears snapshots and retires connections from reuse. On a phone, switch between Wi-Fi and cellular while a reconnect timer is running and check that a new route wakes the retry. A healthy shell should stay open.

For an optional read-only integration check, provide SHELLY_TEST_USER, SHELLY_TEST_SERVER and SHELLY_TEST_PIN through the process environment. Use a disposable SSH server on port 2222 with none authentication, SFTP and a verified SHA256 host fingerprint. Treat token usernames as credentials. Run the following command and remove the variables when finished.

~~~powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*RemoteSmokeTest' --rerun-tasks
~~~

## Disposable transfer test

Use a Python environment with AsyncSSH installed (tested with 2.25.0). Run from the project root.

~~~powershell
python tools/transfer_fixture.py
~~~

The fixture prints a temporary directory and listens only on 127.0.0.1 port 39472. It serves a disposable SFTP tree and synthetic shell responses. Only forwarding back to this same test port is allowed. In a second PowerShell window set the directory printed by the first command.

~~~powershell
$env:SHELLY_TRANSFER_FIXTURE = '<temporary directory>'
.\gradlew.bat :app:testDebugUnitTest
~~~

The integration test deliberately stalls a read for 98 seconds to exercise the 90-second watchdog. Allow several minutes. Stop the fixture with Ctrl+C. The separate OpenSSH LoopbackTest requires its original Linux fixture and uses a different variable, SHELLY_FIXTURE.

## Tailscale login test

TailscaleLoginTest needs AsyncSSH too. Run `python tools/tailscale_fixture.py`, set SHELLY_TAILSCALE_FIXTURE to 1 in a second window and run the tests. The fixture listens on 127.0.0.1 port 39473 and copies how Tailscale SSH signs in. It does not replace a check on a real tailnet.

## Terminal browser tests

Run with Node, Playwright and Chromium. Set CHROMIUM to the browser executable and run node app/src/test/js/terminal-touch.cjs from the root. The test uses the bundled assets and emulates Android platform selection in xterm.
