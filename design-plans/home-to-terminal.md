# Shelly from Home to the first terminal frame

Written against bfa4235 and the current uncommitted Android changes. Source review only. All UI paths below are relative to `app/src/main/java/com/shelly/app/ui/`. Run commands from the repository root.

## Design language

- Audited surface — Home, Hosts, Recent activity and the handoff to Terminal.
- Design sources — `AGENTS.md` and `docs/redesign/COMPONENTS.md` under Rendering and maintenance.
- Documented decisions — Keep inset cards, system typography, theme roles, accessible targets, directional navigation and the saved motion preference.
- Governing owners and consumers — `theme/Theme.kt`, `design/ShellyMotion.kt`, `navigation/AppNav.kt` and the screens below. Keep Home's fast file access and Hosts' richer metadata.
- Explicit exceptions — Quick connect retains exact-name and SSH address parsing.

## Findings

| # | Problem | Evidence | Proposed change | Scope | Confidence |
| --- | --- | --- | --- | --- | --- |
| 1 | One destination has two names | AppNav.kt 122, 724 and 748 show Home. RecentActivityScreen.kt 152 says Pin to Home. ConnectionsScreen.kt 365 and HostsScreen.kt 285 say Pin to Connections. | Use Pin to Home everywhere | Three host menus | High |
| 2 | Header collapse starts after different physical distances | ConnectionsScreen.kt 134 compares pixel offset with 24. Lines 283–286 animate grid padding from 18dp to 4dp with a default spring outside ShellyMotion. | Test a fixed header inset that scrolls with the grid | Home | High for density difference, frame impact unknown |
| 3 | Search repeats work independent of the query | HostsViewModel.kt 17–22 filters before HostsScreen.kt 61–65 sorts. Lines 70–72 repeat the saved-host scan in ../data/Tailscale.kt 135. | Cache ordering and saved-device exclusion independently of typing | Hosts | High for repeated work, latency unknown |

## Improve first

Start with the pin action. It has a clear existing exemplar and can be validated without changing stored preferences or connection behavior.

## Plan 1 · One name for pinning

1. In `connections/ConnectionsScreen.kt` and `hosts/HostsScreen.kt` use the wording from `library/RecentActivityScreen.kt`. Keep ShellyMenuItem, the pin icon, Unpin, and existing callbacks. Use one shared string resource for the three positive labels.
2. With a saved host without an active session, pin from Hosts, check Home's Pinned section, then unpin from Recent activity. Verify an open session is still excluded from duplicate Home rows. Keep the internal connections route unchanged.
3. Add a Compose regression check in `app/src/test/java/com/shelly/app/WorkspaceTest.kt`. Revisit if the visible tab name changes.

## Plan 2 · Steady Home scrolling

1. Record slow drags, reversals near the top and flings in the current Home grid. At 2× density the threshold is 12dp and at 3× it is 8dp. Compare identical gestures on each build.
2. In `connections/ConnectionsScreen.kt` remove the collapsed state and animated top padding. Keep the existing expanded 18dp top inset, 4dp bottom inset, 48dp add button and grid scrolling. The heading already scrolls out as the first grid item.
3. Verify the search field tracks the finger without a second shift. Check landscape with keyboard open. Keep tab fades, forward and back slides and press feedback. MainActivity.kt 172–181 already combines Android and app motion scales. Avoid scaling twice.
4. Retain the change only if it preserves usable space and improves scroll stability. If collapse is required, revisit the design before changing shared timings.

## Plan 3 · Responsive host search

1. In `hosts/HostsViewModel.kt` cache per-group ordered lists by host snapshot and sort mode. Apply the current predicate to those lists. Preserve the order of groups by first matching host in the original input, favorite priority, ties and stable IDs. Keep sort mode saveable in `hosts/HostsScreen.kt`.
2. In HostsScreen cache unsaved devices by device and host snapshots using TailnetDevice.isSaved. Filter that result with the trimmed query. Keep aliases, case handling, trailing dots and the All-only display rule. Leave network refresh and Quick connect alone.
3. Compare old and new output IDs and group order for both sorts, all filters, duplicate labels, tags, no results, pin changes and tailnet refresh. Extend WorkspaceTest and TailscaleTest. Verify changing only the query never triggers sorting or saved-device exclusion. Rework the cache if updates show stale results.

## Validation and rollout

- Before behavior changes, run `./gradlew.bat :app:testDebugUnitTest` and repeat after each change. Separate existing failures from regressions.
- Use a dedicated physical phone and the isolated benchmark package described in `benchmark/README.md`. Run `./gradlew.bat -PshellyBenchmark=true -PshellyModern=true :benchmark:connectedBenchmarkAndroidTest`. Compare the same device, build variant, refresh rate and motion setting across runs.
- Extend `benchmark/src/main/java/com/shelly/benchmark/Startup.kt` beyond cold launch, navigation and Sessions scrolling. Add Home scroll reversals and Hosts typing with 30 and 300 synthetic hosts plus a local device fixture. Track median cold startup, p95 frame overrun and p95 time from input to correct rows. Repeat paired runs and require improvements larger than run-to-run variation.
- Measure tap to first visible feedback, connection readiness and first painted output separately. Test a fresh session and resuming buffered output with a controlled fixture. Inspect `terminal/TerminalSurface.kt` renderOutput and replayHistory only if traces show a local delay. Preserve output order and session state.
- Capture Home, Hosts and Recent activity in light and dark at 360dp, 600dp and 840dp, with default and large text, long endpoints, keyboard open and closed. Compare title, endpoint, pin and menu placement side by side. Check Off, Fast, Smooth and Android animations disabled. Expand to Sessions, Files and Settings after confirming which visual differences interfere with tasks.
- After acceptance record the pin wording and Home scroll decision in `docs/redesign/COMPONENTS.md`. Record measured results and fixture sizes in `benchmark/README.md`. Keep performance claims out until then.
