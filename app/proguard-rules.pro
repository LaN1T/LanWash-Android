# R8 для release. Библиотеки (Room, Hilt, WorkManager, kotlinx.serialization, CameraX, ML Kit)
# приносят свои consumer-правила; здесь — только то, что нужно сверх них.

# Логи в release не нужны: вызовы Log.v/d/i вырезаются целиком (MASVS-STORAGE-2).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Модели хранятся в Room как JSON через kotlinx.serialization: сериализаторы генерируются плагином,
# но имена полей должны совпадать с уже сохранёнными данными.
-keepclassmembers @kotlinx.serialization.Serializable class ru.lanwash.demo.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
    <fields>;
}
-keep,includedescriptorclasses class ru.lanwash.demo.**$$serializer { *; }

# Yandex MapKit вызывает свой код из нативной части через JNI и рефлексию.
-keep class com.yandex.** { *; }
-dontwarn com.yandex.**

# Аннотации и сигнатуры нужны рефлексии сериализации и Hilt.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
