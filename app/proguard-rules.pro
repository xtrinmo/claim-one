# Rust resolves JNI symbols from these exact class and method names.
-keep class com.freevault.app.security.NativeVault { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Gson serializes/deserializes these DTO fields by their JSON names.
-keep class com.freevault.app.data.Giveaway { *; }
-keep class com.freevault.app.security.AccountSecret { *; }
-keep class com.freevault.app.security.AccountSummary { *; }
-keep class com.freevault.app.security.VaultStatus { *; }
-keep class com.freevault.app.security.TotpCode { *; }
-keep class com.freevault.app.security.NotificationCandidate { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
