# Rust resolves JNI symbols from these exact class and method names.
-keep class com.claimone.app.security.NativeVault { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Gson serializes/deserializes these DTO fields by their JSON names.
-keep class com.claimone.app.data.Giveaway { *; }
-keep class com.claimone.app.security.AccountSecret { *; }
-keep class com.claimone.app.security.AccountSummary { *; }
-keep class com.claimone.app.security.VaultStatus { *; }
-keep class com.claimone.app.security.TotpCode { *; }
-keep class com.claimone.app.security.NotificationCandidate { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
