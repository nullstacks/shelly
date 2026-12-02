# Shelly

Shelly is an Android SSH client with a tabbed terminal, an SFTP file browser, and on-device SSH key management. Shelly stores passwords and private keys using Android Keystore encryption.

## Install

Download the signed APK from [GitHub Releases](https://github.com/nullstacks/shelly/releases/latest). Shelly requires Android 8.0 or later.

If you are replacing a debug build, Android requires a clean install because the APKs have different signing keys. Uninstalling the debug build clears its local data.

## Build

Use JDK 17 and the Android 35 SDK. Open the project in Android Studio or run the Gradle wrapper.

```powershell
.\gradlew.bat :app:assembleDebug
```

For a release build, run `:app:assembleRelease` and sign the resulting APK with your Android release key before distributing it.
