# libadb-android talks to adbd over plain sockets; keep its public API intact for R8.
-keep class io.github.muntashirakon.adb.** { *; }
-keep class io.github.muntashirakon.crypto.** { *; }
-dontwarn io.github.muntashirakon.adb.**
-dontwarn org.conscrypt.**
# BouncyCastle service lookups used by libadb-android.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-dontwarn org.bouncycastle.**
