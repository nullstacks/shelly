# JSch looks up SSH algorithms and authentication handlers by configured class name.
-keep,allowoptimization class com.jcraft.jsch.** extends com.jcraft.jsch.KeyExchange { <init>(); }
-keep,allowoptimization class com.jcraft.jsch.** extends com.jcraft.jsch.UserAuth { <init>(); }
-keep,allowoptimization class com.jcraft.jsch.CipherNone { <init>(); }
-keep,allowoptimization class com.jcraft.jsch.jce.**,com.jcraft.jsch.bc.**,com.jcraft.jsch.jbcrypt.**,com.jcraft.jsch.jzlib.** { <init>(); }
-keep class com.shelly.app.data.Pty { *; }
