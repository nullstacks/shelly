# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack
The app is Kotlin and Jetpack Compose. The landing page is a web surface: static HTML, CSS and a little JavaScript, suited to GitHub Pages. It stands beside the existing site on the `web` branch, which stays as it is.

## Users
First: home lab and hobby users with a Raspberry Pi, NAS or VPS, who want to check and fix things from the couch or away from home. Others: developers and administrators who are away from a laptop.

## Product Purpose
Shelly manages servers over SSH from an Android phone or tablet. Success is finishing a small server job on the phone without needing a computer.

## Positioning
Everything in one app: terminal, files, monitoring, tunnels and automation share the same saved hosts, instead of several separate apps.

## Capabilities and Constraints
- Tabbed terminal, background sessions, tmux, Mosh, 18 color schemes, four offline fonts.
- SFTP browse, preview, edit and multi-file actions.
- Linux monitoring: CPU, memory, disk, processes, services, journal, Docker, Podman.
- Reviewed commands and runbooks across chosen hosts. Local, remote and SOCKS tunnels.
- Optional Alpine Linux on the phone, without root. Optional AI assistant with the user's own provider, off by default.
- Android 8.0 or later. Installed as an APK from GitHub Releases. Version 0.27.0.
- Source-available, not open source. Not on Google Play.

## Brand Commitments
- Name: Shelly. Logo: solid pale shell on a bright purple tile (`docs/shelly-logo.svg`). On dark sections use the lilac shell on dark purple (`docs/shelly-logo-dark.svg`). Mascot: a hermit crab with a purple spiral shell.
- The user asked that the landing page take no inspiration from the old site.

## Evidence on Hand
- Current app screenshots in `docs/images` and `docs/workspace`, all with sample data.
- Mascot art in `app/src/main/res/drawable-nodpi/shelly_*.webp`.
- No testimonials, user counts, press, awards or benchmarks exist. Do not invent any.

## Product Principles
- Show the real app doing real jobs.
- Say plainly what is optional, off by default or limited to Linux servers.
- Never imply a Shelly account, a Play Store listing or open source licensing.

## Accessibility & Inclusion
Large text, right-to-left layouts, reduced motion and screen readers are supported in the app. The page should meet WCAG AA.
