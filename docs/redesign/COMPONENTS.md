# Shelly shared UI · Preview 5

These are internal Jetpack Compose components. A screen passes the data its action can use and handles the result. Each open sheet keeps its own search and scroll position. No shared singleton holds a selected server or command.

## Host and file artwork

Use `OsAvatar(host.displayOs)` for connections. New hosts default to Automatic. Existing saved systems are treated as manual choices, including legacy Linux profiles whose default and explicit selections were indistinguishable. Re-select Automatic and save to clear a cached result. The next supported session will try again. The host key and credential checks stay unchanged.

A separate, bounded SSH exec channel reads the kernel name and distribution ID after a terminal or SFTP channel opens, or following the first Monitor request. This check never writes to the terminal or command history. A server may restrict additional channels, or close the session before the check finishes. The default server symbol remains in that case. Native Windows SSH can be identified from the Windows OpenSSH banner. Mosh-only connections require a manual choice or a successful SSH check elsewhere. Local Linux always shows Alpine.

Use `FileIcon(file, side)` for remote entries. Directory names, exact filenames, compound extensions, simple suffixes and executable permissions are matched locally. A link to a directory retains the directory artwork. Program and file marks indicate names and types, never verified content or trust.

## Choose a component

| Use case | Component | Caller responsibility |
| --- | --- | --- |
| Select a server from a field | `HostSelector` | Supply eligible hosts and the active host. Set `embedded` for an existing card and pass an optional refresh action. |
| Open from a button or menu | `ShellyHostPicker` | Set the title, close the sheet on selection and start the requested action once. |
| Filter command history | `HostChoiceList` inside `ShellySheet` | Include archived IDs only for history filters. Offer All hosts to clear. |
| Select a snippet or command | `ShellyTextPicker` | Supply a stable ID, title and detail. Use `sorted = false` for chronological data. Keep the command review step. |
| Build another searchable list | `ShellyPicker<T>` inside `ShellySheet` | Provide preordered items, stable keys, a case-insensitive predicate and a row. |
| Show a settings group | `ShellySection`, `GroupRow`, `SwitchRow` | Use inset dividers between rows. Navigation rows and switches share `ShellyListRow`. |
| Offer a short list of actions | `ShellyMenu`, `ShellyMenuItem`, `ChoiceMenu` | Keep enabled states, labels and callbacks in the feature. |
| Ask for confirmation | `ShellyConfirmation` | Pass a close callback that only dismisses. Confirm closes first, then invokes the action. Use `Presentation.Disconnect` for shell prompts with a separate Cancel surface. |
| Present custom content | `ShellyAlert`, `ShellySheet` | Keep validation, long-running work and errors in the feature. |
| Show feedback | `ShellySnackbarHost`, `ShellyProgress`, `WorkspaceEmpty` | Supply progress, status or recovery actions. |

## Host selection

The picker groups pinned hosts first and sorts each group by case-insensitive label, then ID. Search matches the label, address, username or endpoint. Each row exposes the endpoint and a selected state. Matching names remain separate because list keys and actions use IDs.

For a jump host, remove the edited server from the eligible list and pass a clear callback for None. For key installation, supply saved hosts only. New shell and file tabs use their workspace's eligible connections. History may include a removed server with no connection object.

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

`ShellyField` always fills its width. In a form, use `ShellyToggleField` for an on or off choice. Use `ShellyCheckRow` for checks with a label, so the whole row can be tapped. The terminal key bar, tray and tabs keep their own tighter spacing.

## Widgets

Home screen widgets live in the `widget` package and use Glance, not the shared Compose components. `WidgetColors` reads the same `ShellPalette`, and widgets keep the spacing above: 16dp insets, 12dp from icon to text, and 48dp touch targets.

- Lay out from `LocalSize`, and check 110dp square, 250 × 110dp and larger sizes with 200% text. `WidgetTest` draws every size and state and fails if text is cut off.
- Draw shapes and `ShellIcons` through `WidgetArt` in white, then tint them. The launcher can then switch between light and dark without waiting for Shelly.
- Open screens through `WidgetLaunchActivity`. `MainActivity` is exported and must never accept a host to connect to.
- Background work runs with `Unattended`, so it can never show or wait for a prompt.

## Prompts and sheets

Use `ShellyAlert` or `ShellyConfirmation` for prompts. `Action`, `Destructive` and `Disconnect` appear as a panel on the bottom edge of phones, and `Alert` and `Form` as a centered card. Put plain Shelly buttons in the button slots: `LocalAlertRole` gives them the filled style. Do not color their labels, because destructive buttons already have a red fill. Focus the first field of a form when it opens.

`ShellySheet` is opaque and stops below the status bar. Give long content its own scrolling area.
