# Shelly 0.32.0 refinement checks

[Open the six before-and-after comparisons](index.html). Each image opens the original PNG. The captures use an isolated Android 13 emulator at 420 dpi and a demo host. The debug app used a separate package from the installed release. The screenshots use demo data. The separate [remote checks](index.html#remote) used a user-provided Instabox host.

## 0.34.0 follow-up

The debug suite ran 355 tests with 352 passing and three optional integration checks skipped (LoopbackTest, RemoteSmokeTest and TransferFixtureTest). The six Tailscale login tests ran against the local AsyncSSH fixture. The emulator used Windows’ Tailscale route to open a WSL2 shell from Library → Hosts. The browser-console filter was added after that session and tested with simulated API responses for online and offline consoles and an offline Linux server.

The agent UI tests capture cards, the sidebar, history and branches in Dark and Light at 390 dp and Dim at 320 dp with 130% text. Public screenshots use sample data. The website’s agent tabs were checked at 360 and 1280 pixels.

## 0.33.0 follow-up

Monitor Health and the terminal bars were checked with Compose captures in Light, Dark and Dim at 320, 390 and 840 dp, and at 130% text. The Health commands ran against a user-provided Instabox host and returned every section. `terminalBarsAreSlim` checks the bar heights. The bars now use 40 dp tap areas, below the recommended 48 dp, to keep the spacing even. The full Android run had 327 tests with no failures and 9 skipped. A live agent session was not checked.

## 0.32.1 follow-up

Home now keeps the file and menu controls beside the host. The [updated 320 dp capture](home-inline-actions.png) uses 150% text and a synthetic long username. The Compose test `narrowHomeKeepsLongHostActionsInline` checks the text and button bounds and verifies that Files opens independently. The earlier comparisons below describe 0.32.0.

## Verification record

The debug build succeeded. The full Android run passed 311 of 313 tests with zero failures, including the transfer watchdog and Tailscale login fixtures. RemoteSmokeTest passed separately against Instabox. The OpenSSH LoopbackTest remained skipped because its Linux fixture was unavailable. The emulator received a live UDP message using the bundled Mosh executable with a desktop SSH bootstrap. The full in-app Mosh login and physical network transitions remain unverified. All 137 WorkspaceTest cases passed. The Node and Chromium terminal suite passed, including the new cursor preference checks. The table names relevant coverage and does not imply that every state was exercised on a device.

| Screen | What was checked | Evidence |
| --- | --- | --- |
| Welcome and unlock | First launch and returning users | welcomeOpensHomeOnce, welcomeSkipsExistingWorkspaces. Biometric cancellation still needs a device. |
| 1 Home | Adaptive host rows, file actions, RTL and shortcuts | Emulator, narrowHostKeepsPortAndIndependentActions, homeKeepsItsActionsWithHiddenShortcutsAndRtl |
| 2 Hosts | Narrow search, menus and disconnect confirmation | narrowScreenShowsFiltersAndSearchMatchesGroup, hostActionsAndDisconnectConfirmation |
| 3 Host editor | Address validation and returning from key setup | Emulator, HostFormTest, setupKeepsHostDraftAcrossKeyManagement |
| 4 Access | Active tunnel controls and saved profiles | featureActiveTunnelsKeepStopControlsReachable, featureTunnelReviewAndSavedProfileSurviveHiding |
| 5 Local Linux | Local and remote card distinction | Emulator Home. Install and recovery need an isolated Linux environment. |
| 6 Sessions | Shell switching, restored workspace and previews | Emulator, openTwoShellsAndReturn, sessionsPreviewUsesTheExistingShellOnlyAndCanBeHidden |
| 7 Terminal | Keyboard lock action, cursor, selection and paste | lockedKeyboardActionExplainsUnlock, terminal-touch.cjs |
| 8 Agent workspace | Separate keys and toolbar layouts | agentsKeepTheirOwnKeys, agentBarNarrowLargeText, agentBarTablet |
| 9 Assistant | Context review, chat and approvals | assistantSetupDiscoveryAndChat, attachmentsNeedReviewAndCommandsNeedConfirmation |
| 10 Files | Folder position after an insertion, transfer queue, preview drafts and separate browsers | folderReturnAndTransferKeepVisibleEntry, transferProgressAndPause, previewBottomAndSwitchingPreservePositionAndDraft, separateFileSessionsAndHostRemoval |
| 11 Monitor | Category layout, workload controls, narrow and enlarged layouts | Emulator, compactMonitorAndActionMenu, monitorControlsAndWorkloads, monitorWithLargeText |
| 12 Library | Entry points, activity labels and settings visibility | Emulator, libraryScreenshots, featureTabsUpdateLiveAndResetWithoutChangingAppearance |
| 13 Command history | Host and source filters | libraryScreenshots, deletedHostIsOnlyAHistoryFilter |
| 14 Recent connections | Pin filtering, file actions, history and removal | recentActivityFiltersAndRemovalPreserveHosts |
| 15 Snippets | Editor layout at large text sizes | snippetFormSharesOneGridWithLargeText |
| 16 SSH keys | Add-key sheet and return to draft | addKeySheetAlignsWithItsTitle, setupKeepsHostDraftAcrossKeyManagement |
| 17 Known hosts | Fingerprint visibility and removal prompt | Source review. Confirm cancellation and re-verification on a disposable endpoint. |
| 18 Automation | Review, cancellation and partial retries | automationReviewAndCancel, batchStopsAtFailureAndRetriesOnlyTheRest |
| 19 Settings | Motion menu, dock and saved settings | Emulator, appMotionPersists, settingsAndDockRemainAccessible |
| 20 Features | Hide, restore and reset shortcuts | featureShortcutsAndAbout, featureTabsUpdateLiveAndResetWithoutChangingAppearance |
| 21 Background | Six styles, color, size and live updates | backgroundPickerPersistsAllSixStylesAndPreviews, backgroundColorAndPatternSize |
| 22 Terminal appearance | Palette and toolbar persistence | terminalAppearanceSavesPositionAcrossReloadsWithoutChangingPalette |
| 23 Terminal shortcut editor | Drag, create and reset | revisionShortcutDragAndCreate, revisionDragBetweenSectionsAndReset |
| 24 Agent shortcut editor | Separate shortcut layouts | agentsKeepTheirOwnKeys, agentTerminalOpensItsKeyEditor |
| 25 Backup | Toggle labels, blockers and restore copy | backupLabelsToggleTheirChecks and source review. A full replacement restore was not performed. |
| 26 AI settings | Provider setup, discovery and chat | assistantSetupDiscoveryAndChat, AiClientTest |

## About and manual updates

[Settings entry](about-settings.png) · [About screen](about-screen.png) · [150% text](about-large.png)

On the Android 13 emulator, the manual check identified 0.31.0 as the latest public release before publication. The 319-test run had 316 passes, two skipped integration cases and one outdated assertion that expected the version to be displayed as a standalone card. The revised featureShortcutsAndAbout test opens the menu, checks all five links and returns to Settings. It passed alongside both version comparison tests.

## Agents follow-up

The updated debug APK opened Sessions → Agents on the Android 13 emulator. All 99 selected agent, workspace and remote tests passed. These overlap the earlier suite. The transcript test covers quick returns, a different conversation and closing the idle stream after the grace period. The file suggestion test uses over 10,000 paths.

On Instabox, two separate SSH commands took 1,295 ms and the combined command took 638 ms in one run. A shell function stood in for tmux so the test could verify the scroll reset and pane selection order without changing running sessions. These measurements exclude terminal rendering, starting a model and waiting for its response. A local repository with a nested directory verified the combined Git status command. No live coding agent was started.

## Performance and remaining release checks

The benchmark APK and runner compiled. Instrumentation stalled during startup on the emulator and was stopped. The [timing comparison](index.html#timing) uses Android activity launch times and gfxinfo instead. The separate runner has no completed results.

For release validation, enable the benchmark module with `-PshellyBenchmark=true`. Use the same Android 12 or newer physical phone and refresh rate for both builds. Run StartupTiming.coldLaunch, FrameTiming.navigation and FrameTiming.sessionsScroll three times each with five iterations per run. Check initial display, frame overrun, tap latency, keyboard readiness and retained sessions after 20 open and close cycles. Verify TalkBack order, rotation, split screen, hardware keyboard and reduced motion across the main journeys. Do not infer these results from the screenshots.
