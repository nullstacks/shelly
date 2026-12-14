# Android terminal processes
The standalone GPLv3 Mosh executables and terminfo database come from https://github.com/connectbot/mosh4android/releases/tag/android-2026.11.12 . The corresponding upstream source including its build scripts is in source.tar.gz. See the upstream COPYING file. Verify each upstream mosh-android-ABI.zip against SHA256SUMS and extract mosh-client as app/src/main/jniLibs/ABI/libmoshexec.so. Extract share/terminfo/x/xterm-256color from terminfo.zip as app/src/main/assets/xterm-256color.

The separate JNI bridge starts the executable on a pseudoterminal. Run bash native/build.sh with ANDROID_NDK_HOME set to NDK r27d on Linux to rebuild the bridge.
