# SQLCipher invokes native methods through JNI. Keep its bridge classes and names.
-keep class net.sqlcipher.** { *; }

# Room generates DAO implementations at compile time; no broad Room keep rules are needed.
