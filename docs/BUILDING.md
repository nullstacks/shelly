# Building Shelly

Use JDK 17 and Android SDK Platform 36. Open the project in Android Studio or run the Gradle wrapper from the repository root.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Build a debug APK | `./gradlew :app:assembleDebug` | `.\gradlew.bat :app:assembleDebug` |
| Build the separate Terminal preview | `./gradlew -PshellyPreview=true -PshellySideBySide=true -PshellyTerminalPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true -PshellySideBySide=true -PshellyTerminalPreview=true :app:assembleRelease` |
| Build for the existing AI preview channel | `./gradlew -PshellyPreview=true -PshellySideBySide=true -PshellyAiPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true -PshellySideBySide=true -PshellyAiPreview=true :app:assembleRelease` |
| Build an optimized preview | `./gradlew -PshellyPreview=true :app:assembleRelease` | `.\gradlew.bat -PshellyPreview=true :app:assembleRelease` |
| Build a release APK | `./gradlew :app:assembleRelease` | `.\gradlew.bat :app:assembleRelease` |
| Run unit and Compose UI tests | `./gradlew :app:testDebugUnitTest` | `.\gradlew.bat :app:testDebugUnitTest` |
| Run lint | `./gradlew :app:lintDebug` | `.\gradlew.bat :app:lintDebug` |

The Terminal preview flags create **Shelly Terminal Preview** (`com.shelly.app.terminal.preview`). The AI preview flags retain the earlier `com.shelly.app.ai.preview` package, but Android only permits upgrades signed by the same key as the installed app. For local builds, keep your local preview signing key. Never uninstall an app containing settings or data you still need.

Find the APKs under `app/build/outputs/apk/`. The optimized preview uses R8 and resource shrinking with the debug package name and local debug signing key. Android requires the same signing key to update an installed preview. For a separate installation named **Shelly Preview** (package `com.shelly.app.preview`), add `-PshellySideBySide=true` alongside `-PshellyPreview=true`. Each installation has its own data. For public distribution, build without the preview flag and sign with your Android release key.

## Release signing

`app:assembleRelease` signs the release APK automatically when `keystore.properties` exists in the repository root. Both the properties file and the keystore are git-ignored, so never commit them. Preview builds (`-PshellyPreview=true`) still use the debug signing key.

```properties
storeFile=shelly-release.jks
storePassword=<password>
keyAlias=shelly
keyPassword=<password>
```

Without `keystore.properties` the release variant still builds, but the APK is left unsigned.

Back up `shelly-release.jks` and its password somewhere safe: every future update of an installed Shelly build must be signed with the same key, and losing it means shipping under a new application identity.

For the bundled Mosh and PRoot executables, their licences (PRoot is GPL-2.0; its source is linked there), and native bridge build instructions, see [native/README.md](../native/README.md).

## Agent approval checks

Run `python3 app/src/test/agent_approval.py -v` on Linux or WSL. These checks use a temporary home and simulated agent processes to test reconnects, separate decisions, terminal handoff and cancellation.

## Check the optimized regular expressions

Run `python3 app/src/test/icu_regex.py path/to/app-release.apk` with Linux ICU installed. This checks the patterns against ICU, including the exact command template inside the optimized APK. The JVM suite uses a different regex engine.
