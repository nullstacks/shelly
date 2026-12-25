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

Shelly runs Mosh and PRoot as separate programs. You may copy, modify and share those programs under their GPL licenses.

Libraries downloaded by the build, such as AndroidX, Kotlin, OkHttp, JSch and Bouncy Castle, are listed in [app/build.gradle.kts](app/build.gradle.kts) and keep their own licenses. Alpine Linux is downloaded separately, only when you turn on Local Linux.

Operating system names and logos belong to their owners. Their use here identifies the systems and does not imply endorsement.
