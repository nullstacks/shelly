# Local verification for Shelly Preview 11

## File manager and navigation

In Settings → General → Animations, select Fast (56% duration), Smooth (default), or Off for Compose animations. The preference is stored with the other appearance settings. Main tabs slide according to their position in the dock. Detail screens reverse direction on Back.

While viewing a text file, drag the right edge to move through the document. The thumb reflects the visible lines, including partially wrapped lines. The File actions menu still offers jumps to the top and bottom.

Transfer cards use the current file for progress during folder transfers. The percentage, total size and estimated time appear only when the source provides a size. Pause and Resume control an active transfer. Retry restarts it. Check the remote destination before retrying an interrupted write.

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

## Terminal browser tests

Run with Node, Playwright and Chromium. Set CHROMIUM to the browser executable and run node app/src/test/js/terminal-touch.cjs from the root. The test uses the bundled assets and emulates Android platform selection in xterm.
