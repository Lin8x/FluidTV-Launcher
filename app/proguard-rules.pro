-keepattributes *Annotation*

# Optional parts of libraries that Android doesn't ship (Kerberos in smbj, Java EL in mbassador).
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
# Optional JSch extras for desktops (Windows Pageant, log4j, Unix sockets).
-dontwarn com.sun.jna.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.newsclub.net.unix.**
-dontwarn org.slf4j.**

# Libraries that find their own classes by reflection or JNI.
-keep class com.jcraft.jsch.** { *; }
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class com.github.luben.zstd.** { *; }
