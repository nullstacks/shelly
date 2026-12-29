# Third-party notices

The [Shelly license](LICENSE) does not apply to the material below. Each item keeps its own license.

## Bundled in this repository and the APK

| Component | License | Details |
| --- | --- | --- |
| Mosh executables and terminfo | GPL-3.0 | [License](app/src/main/assets/mosh-LICENSE), [source](native/README.md) |
| PRoot and its loaders | GPL-2.0-or-later | [Source and versions](native/README.md) |
| libtalloc | LGPL-3.0-or-later | [Source and versions](native/README.md) |
| libandroid-shmem | BSD-3-Clause | [Source and versions](native/README.md) |
| xterm.js and its fit add-on | MIT | [xterm.js](app/src/main/assets/terminal/xterm-LICENSE), [add-on](app/src/main/assets/terminal/addon-fit-LICENSE) |
| Terminal color schemes | MIT | [License](app/src/main/assets/terminal/color-schemes-LICENSE) |
| Cascadia Code, Fira Code, JetBrains Mono, Source Code Pro | OFL-1.1 | [License files](app/src/main/assets/terminal/fonts) |
| Space Grotesk | OFL-1.1 | [License](app/src/main/assets/licenses/SpaceGrotesk-OFL.txt) |
| Lucide icons | ISC, with parts under MIT | [License](app/src/main/assets/licenses/Lucide.txt) |
| Simple Icons | CC0-1.0 | [License](icons/brands/LICENSE.md), [disclaimer](icons/brands/DISCLAIMER.md) |
| LobeHub Icons, for coding agents | MIT | [License](app/src/main/assets/licenses/LobeIcons.txt), [list](icons/brands/SOURCES.md) |

Shelly runs Mosh and PRoot as separate programs. You may copy, modify and share those programs under their GPL licenses.

Libraries downloaded by the build, such as AndroidX, Kotlin, OkHttp, JSch and Bouncy Castle, are listed in [app/build.gradle.kts](app/build.gradle.kts) and keep their own licenses. Alpine Linux is downloaded separately, only when you turn on Local Linux.

Names and logos of operating systems and coding agents belong to their owners. Their use here identifies them and does not imply endorsement.

## Development tools

The [draw-icons skill](https://github.com/ronykax/skills/tree/04bcf6ecdfc7d0b6ec0193db18289b44744d246a/skills/draw-icons) is included for contributors under the [Apache License 2.0](.claude/skills/draw-icons/LICENSE). It is excluded from the Android app.
