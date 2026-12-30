# Shelly shared UI · Preview 5

These are internal Jetpack Compose components. A screen passes the data its action can use and handles the result. Each open sheet keeps its own search and scroll position. No shared singleton holds a selected server or command.

## Responsive rows and controls

Use `ShellyHostRow` for a host identity with an avatar and optional actions. Pass the complete endpoint including its port. On Home, set `compact = true` to keep actions beside the single-line name and address. Other screens can let the row place actions below long details. Use `ShellyPair` for two weighted controls that should stack at large text sizes. See the [emulator comparisons](refinement/index.html).

## Host and file artwork

Use `OsAvatar(host.displayOs)` for connections. New hosts default to Automatic. Existing saved systems are treated as manual choices, including legacy Linux profiles whose default and explicit selections were indistinguishable. Re-select Automatic and save to clear a cached result. The next supported session will try again. The host key and credential checks stay unchanged.

A separate, bounded SSH exec channel reads the kernel name and distribution ID after a terminal or SFTP channel opens, or following the first Monitor request. This check never writes to the terminal or command history. A server may restrict additional channels, or close the session before the check finishes. The default server symbol remains in that case. Native Windows SSH can be identified from the Windows OpenSSH banner. Mosh-only connections require a manual choice or a successful SSH check elsewhere. Local Linux always shows Alpine.

Use `FileIcon(file, side)` for remote entries. Directory names, exact filenames, compound extensions, simple suffixes and executable permissions are matched locally. A link to a directory retains the directory artwork. Program and file marks indicate names and types, never verified content or trust.

## Choose a component

| Use case | Component | Caller responsibility |
| --- | --- | --- |
| Select a server from a field | `HostSelector` | Supply eligible hosts and the active host. Set `embedded` for an existing card and pass an optional refresh action. |
| Choose an SSH key in a form | `ShellyKeyField` | Pass the saved keys and open the Keys screen from `manage`. A deleted key shows as none chosen. |
| Show the route to a host | `ShellyRouteCard` | Pass hosts from `jumpCandidates`, which leaves out loops. |
| Choose one of a few options | `ShellySegments` | List positions that cannot be used in `unavailable`, and say why below the control. |
| Open from a button or menu | `ShellyHostPicker` | Set the title, close the sheet on selection and start the requested action once. |
| Filter command history | `HostChoiceList` inside `ShellySheet` | Include archived IDs only for history filters. Offer All hosts to clear. |
| Select a snippet or command | `ShellyTextPicker` | Supply a stable ID, title and detail. Use `sorted = false` for chronological data. Keep the command review step. |
| Build another searchable list | `ShellyPicker<T>` inside `ShellySheet` | Provide preordered items, stable keys, a case-insensitive predicate and a row. |
| Show a settings group | `ShellySection`, `GroupRow`, `SwitchRow` | Use inset dividers between rows. Navigation rows and switches share `ShellyListRow`. |
| Offer a short list of actions | `ShellyMenu`, `ShellyMenuItem`, `ChoiceMenu` | Keep enabled states, labels and callbacks in the feature. |
| Ask for confirmation | `ShellyConfirmation` | Pass a close callback that only dismisses. Confirm closes first, then invokes the action. Use `Presentation.Disconnect` for shell prompts with a separate Cancel surface. |
| Present custom content | `ShellyAlert`, `ShellySheet` | Keep validation, long-running work and errors in the feature. |
| Show code changes | `ShellyDiffLine`, `ShellyDiffBox`, `ShellyDiffGap` | Pass parsed `CodeLine`s. Code always runs left to right. Use `leftToRight()` for blocks and `inOrder()` for a path or command in a row. |
| Dictate text | `rememberDictation`, `rememberMicrophone`, `DictationBar` | Explain the online speech service when `mayUseNetwork` is true. Put the text in a draft and never send it. |
| Show a notice over a page | `ShellyNotice`, `NoticeText`, `NoticeButton` | Dark in both themes. Its colors are in `values/notice.xml`. Phone notifications use Android's standard style instead. Use `NoticeAccent`, not `Accent`, on it. |
| Show feedback | `ShellySnackbarHost`, `ShellyProgress`, `WorkspaceEmpty` | Supply progress, status or recovery actions. |

## Host selection

The picker groups pinned hosts first and sorts each group by case-insensitive label, then ID. Search matches the label, address, username or endpoint. Each row exposes the endpoint and a selected state. Matching names remain separate because list keys and actions use IDs.

For a jump host, use `ShellyRouteCard` with a switch above it. Turning the switch off means a direct connection. In the host form both sit under Advanced, whose closed row names every changed setting and any choice that blocks saving. For key installation, supply saved hosts only. New shell and file tabs use their workspace's eligible connections. History may include a removed server with no connection object.

Automation uses the same host row and matching logic with checkboxes. Group selection still skips protected production hosts. The Sessions page keeps its shell and tmux actions inline. Quick connect keeps exact-name matching and SSH address parsing.

## Rendering and maintenance

Keep screen data immutable between emissions. Host sorting is cached separately from filtering. The lazy picker composes visible rows and resets its scroll position for a changed query. Use theme colors and typography, `ShellyMotion` for motion timings and `ShellySearchBar` for search. The design-system test flags direct platform controls and duplicate shared declarations in feature screens.

Run the Compose tests with `SHELLY_SCREENSHOTS` set to a writable directory to capture the picker examples. Review both light and dark appearances, keyboard resizing and large fonts. Measure frame pacing on device before reporting a speed change.

## Spacing

Use the tokens in `ui/theme/Theme.kt` so screens share one grid.

| Token | Value | Use |
| --- | --- | --- |
| `PageGutter` | 16dp | Outer edge of cards, dialogs, the dock, snackbars and sheet content |
| `CardInset` | 16dp | Card edge to content, and section labels above a card |
| `ItemGap` | 12dp | Icon to text, and between form fields, prompt buttons and panels |
| `ListGap` | 8dp | Between cards in a list and between chips |
| `RowIcon` / `CardIcon` | 36dp / 40dp | Leading artwork in grouped rows / standalone cards |

When a 48dp icon button ends a card row, use 4dp of end padding so its glyph also sits 16dp from the edge. Text starts at 64dp in grouped rows and 68dp in cards, and dividers start with the text.

`ShellyField` always fills its width. In a form, use `ShellyToggleField` for an on or off choice. Use `ShellyCheckRow` for checks with a label, so the whole row can be tapped. The terminal key bar, tray and tabs keep their own tighter spacing. `DockIcon` uses a 38 by 40dp slot around a 34dp shape in both terminal bars and the Files tab bar, which leaves 3dp on every side. The bars use `TerminalBarShape`. Search and selection buttons use `BarButton` so the bar keeps its height. Rows that scroll behind fixed buttons use `edgeFade`.

## Floating controls

Buttons that belong to a page float over it: a circle for one, a pill for more. Use `WorkspaceBack` for going back and `ShellyFloatingBar` for other buttons. `ScreenScaffold` wraps its own `navigationIcon` and `actions`. Headers have no divider. Inside a sheet or panel, buttons stay plain: provide `LocalOnGlass`. `fadeUnderBar` softens the line where the page scrolls away.

`GlassSurface` is slightly transparent and has no blur. **Reduce transparency** makes it solid. Keep content cards solid.

Every bar that holds a selection has one highlight that slides. Call `rememberSelection`, put `slidingSelection` on the bar and `selectionItem` on each item. It handles unequal widths, wrapped rows, lists and right-to-left layouts, and moves only for a new choice. Its speed follows **Animation speed**, so don't set a duration.

## Monitor Health

`parseHealth` turns the raw reading into a `HealthReading`. Anything the server does not report stays null and its row is left out. `healthHistory` keeps 15 minutes of samples per host and endpoint until the app closes. Charts leave a gap where Shelly was not reading. Use the `ChartCpu`, `ChartMemory` and `ChartDisk` colors, which do not follow the accent.

## Wide windows

From 600dp wide, a full-height sidebar replaces the dock. It is an 88dp rail with icons over labels, or 220dp with labelled rows when the window is at least 840dp wide and 480dp tall. Settings stays at the bottom and joins the scrolling list in short windows.

Inside a card, pass `quiet = true` to `ChoiceMenu` to drop its outline and fill.

## Prompts and sheets

Use `ShellyAlert` or `ShellyConfirmation` for prompts. `Action`, `Destructive` and `Disconnect` appear as a panel on the bottom edge of phones, and `Alert` and `Form` as a centered card. Put plain Shelly buttons in the button slots: `LocalAlertRole` gives them the filled style. Do not color their labels, because destructive buttons already have a red fill. Focus the first field of a form when it opens.

`ShellySheet` is opaque and stops below the status bar. Give long content its own scrolling area.

A sheet with its own pages, such as project review, passes `pages = true` and handles Back itself.

## Agent chat

Every agent with `chat = true` uses the same rows. A reader for its log turns lines into `ChatItem`s, and `AgentChat` draws them, so a new agent needs a reader and an `AgentPlugin`, not a new screen.

- `AgentImages.kt` loads an image when it scrolls into view. Web images wait for a tap. `ImagePreview` is the full-screen viewer.
- `AgentTasks.kt` draws a whole checklist and names each state for screen readers. Only the latest one is open.
- `Subagents.kt` has the button under the header and the sheet. Anything that floats over the chat needs a solid background.
- `AgentRequests.kt` draws approvals, questions and plans. When Shelly can't answer safely, show **Terminal** instead of guessing keys.
- `AgentWorkspace.kt` paints the terminal's own background from edge to edge in **Terminal**, and `SystemBars` keeps the status and navigation icons readable on it. An agent has ended only when its pane is dead or a shell is in front.
- `AgentCard` in `AgentInbox.kt` names its state in words, shows a requested command in its own block, and always says whether the agent runs in tmux or Herdr. `plainRequest` decides what may be approved without opening the agent. Cards and notifications share it, so never add a second rule.
- `ShellySidebar.kt` groups agents and shells by project. `sidebarGroups` sets the order. Branches come from one read-only command per host, and only while the sidebar is visible.
- `GitHistory.kt` draws the lanes that `graphLanes` assigns. `GitBranches.kt` lists branches and pull requests. Neither changes the repository.
- `ShellyFloatingTabs` switches pages of a panel. End every list under it with `FloatingTabsSpace`, and keep fixed bars above it.
- `PreviewButtons` stay dark in every theme because they float over someone else's page.
- `AgentKinds.kt` lists every agent. One without chat needs only a name, a command and a logo. Agents the user adds are `AgentKind`s too, so never compare an agent with a fixed list.
- `AgentBar.kt` has what Chat and Terminal share, such as attaching and dictation, and the ends of the terminal's one bar. The bar itself is `TerminalKeyBar` with `leading` and `trailing`. Text for the agent goes through `AgentDesk.insert`, which types it in Terminal and adds it to the draft in Chat.
- `AgentRuntimes.kt` has everything that differs between tmux and Herdr. Screens ask `pane.runtime` and never run either one directly.
- `terminal-scroll.js` learns how many lines a program moves for each wheel step and sends as many steps as the finger needs. Programs that don't read the mouse get arrow keys and no glide.
- `TerminalCover` in `TerminalPane.kt` stands in front of the terminal until the agent is there to see. It always leaves a way to the terminal, because only that can say what went wrong. Use the terminal's colors on it.

## Assistant and mascots

ChatActions and ChatHistory are shared by Library and the terminal sheet. ShellBuddy draws the mascots in ShellyMascot.kt. They are decorative: one per screen, near a heading or in an empty state, never in a list row or beside a warning. Hide them in windows under 480 dp high and while the keyboard is open.
