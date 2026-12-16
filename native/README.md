# Android terminal processes
The standalone GPLv3 Mosh executables and terminfo database come from https://github.com/connectbot/mosh4android/releases/tag/android-2026.11.12 . The corresponding upstream source including its build scripts is in source.tar.gz. See the upstream COPYING file. Verify each upstream mosh-android-ABI.zip against SHA256SUMS and extract mosh-client as app/src/main/jniLibs/ABI/libmoshexec.so. Extract share/terminfo/x/xterm-256color from terminfo.zip as app/src/main/assets/xterm-256color.

The separate JNI bridge starts the executable on a pseudoterminal. Run bash native/build.sh with ANDROID_NDK_HOME set to NDK r27d on Linux to rebuild the bridge.

# Local Linux (PRoot + Alpine)
The optional local terminal runs an Alpine Linux minirootfs through PRoot. Nothing Linux-specific ships in the APK except PRoot and its two libraries; the Alpine rootfs is downloaded only when the person taps Download and install, from `https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/<arch>/alpine-minirootfs-3.25.1-<arch>.tar.gz`, and is checked against the SHA-256 pinned in `app/src/main/java/com/shelly/app/data/LocalLinux.kt`.

The executables come from Termux packages (https://packages.termux.dev/apt/termux-main/), each .deb verified against the repository index:

| Package | Version | License | Source |
| --- | --- | --- | --- |
| proot | 5.1.107-105 | GPL-2.0-or-later | https://github.com/termux/proot |
| libtalloc | 2.5.0 | LGPL-3.0-or-later | https://www.samba.org/ftp/talloc/ |
| libandroid-shmem | 0.7 | BSD-3-Clause | https://github.com/termux/libandroid-shmem |

They are renamed so Android installs and lets them execute from the native library folder: `bin/proot` → `libproot.so`, `libexec/proot/loader` → `libproot_loader.so`, `libexec/proot/loader32` → `libproot_loader32.so` (64-bit ABIs only), `lib/libtalloc.so.2.5.0` → `libtalloc.so`, `lib/libandroid-shmem.so` unchanged. In `libproot.so` and `libtalloc.so` the single string `libtalloc.so.2\0` is replaced by `libtalloc.so\0\0\0` so the NEEDED entry and SONAME match the renamed file. No code is changed.

Because PRoot is GPL, distributing the APK means offering its corresponding source (the Termux proot tree at the tag for 5.1.107-105 plus Termux's build script). SHA-256 of the files in jniLibs:

```
052423fcc8a4c8c67f7b438ef9970f4c2360a37d9cb7c06f863aaeaa2473c2bd  arm64-v8a/libproot.so
1da54355333cca3fb6ee10e3b82a24df24fb230c99241ce83809bf9e240609b5  arm64-v8a/libproot_loader.so
c429996fee730e1a4fe12625b22dab5a5bc2847a4cae274d36fd4a19cd8299a8  arm64-v8a/libproot_loader32.so
160d39bc0d7ed946f22310d1d6f20addda21b02b0972dffe929fe49951543941  arm64-v8a/libtalloc.so
84475798e07c8174dbbfaec70a827fdb02f19ffa69a589380c13e7507fd0e731  arm64-v8a/libandroid-shmem.so
10413103ddc33a9ddc7f3e8797e238430bdbc34ca84a2b1af339aaee7d537a8c  armeabi-v7a/libproot.so
7c3d9f74b8c8a87c46766d8bbeebeabf24cc4de507690ab04ba7f0190a598500  armeabi-v7a/libproot_loader.so
0dc0d4fa476f42734ae14d8b2bd3ca1bfe4b0e0df5cdacb1564523e15cc5011a  armeabi-v7a/libtalloc.so
ef35602fa6c8bca9081af1594fabeacbd98b6e8921dd6be54484291933b8040f  armeabi-v7a/libandroid-shmem.so
a73e4c15fbe761aac36cf74129cbb4514b5616fd83a22ac25902c2412b5de5f3  x86/libproot.so
8edc6f1cf6d0fe8bd9f47c416a2e770fd046bf3fd81f2739e2826344fab1d947  x86/libproot_loader.so
92bb81423a6841d71fef0855c3b142ef66de70d7fe874be9219c929b4ba58709  x86/libtalloc.so
85e80294b21e90cf02024d27a1f76fb37c81b633a6e532015db943cb27e92445  x86/libandroid-shmem.so
0c08f4264430a1e0ad4c2ec4ee6f4342989d123b5a406672a052a7e3d6de0d26  x86_64/libproot.so
a836b0569c84b1661333d16bacf6b396ff08fea816a5c936a82e08ddeeca8341  x86_64/libproot_loader.so
fd5b394aa0801619e293b76fe6e830a3beb363aed4fa4b9a5a41f1388a0cb9b9  x86_64/libproot_loader32.so
7354442094c5363639cc87e1126e9298442a2546dd2a0699972f74d263901da2  x86_64/libtalloc.so
092926060298acd3778e6239033d7aef1280dcb59aebe021a3719612e6a3465f  x86_64/libandroid-shmem.so
```
