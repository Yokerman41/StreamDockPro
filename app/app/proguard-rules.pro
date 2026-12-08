# ProGuard / R8 rules for Stream Dock Pro

# Gson necesita preservar firmas genéricas y anotaciones @SerializedName
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses, EnclosingMethod

# DTOs de protocolo WebSocket y modelos de dominio serializados con Gson
-keep class com.streamdock.pro.data.models.** { *; }
-keep class com.streamdock.pro.network.dto.** { *; }

# Evitar warnings de módulos opcionales en OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
