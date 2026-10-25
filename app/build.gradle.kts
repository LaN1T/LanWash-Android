import java.util.Properties

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
// Ключ карты: в CI — секрет MAPKIT_API_KEY, локально — mapkit.api.key в local.properties (не коммитится).
val mapkitApiKey = System.getenv("MAPKIT_API_KEY")?.takeIf { it.isNotBlank() } ?: localProperties.getProperty("mapkit.api.key").orEmpty()
// Адрес API для client и business: в CI — секрет LANWASH_API_URL, локально — lanwash.api.url в local.properties.
// Debug без адреса ходит на стенд на этом компьютере (эмулятор видит его как 10.0.2.2); release без HTTPS-адреса не собирается.
val apiUrl = (System.getenv("LANWASH_API_URL")?.takeIf { it.isNotBlank() } ?: localProperties.getProperty("lanwash.api.url").orEmpty()).trim()

// Подпись release. Пароли и keystore никогда не лежат в репозитории:
// CI передаёт LANWASH_KEYSTORE_FILE / LANWASH_KEYSTORE_PASSWORD / LANWASH_KEY_ALIAS / LANWASH_KEY_PASSWORD,
// локально — путь к файлу свойств в local.properties: release.signing.properties=/путь/lanwash-release.properties.
val releaseSigning = Properties().apply {
    localProperties.getProperty("release.signing.properties")?.let { path ->
        val file = File(path)
        if (file.exists()) file.inputStream().use { load(it) }
    }
}
fun signingValue(env: String, key: String): String? = System.getenv(env)?.takeIf { it.isNotBlank() } ?: releaseSigning.getProperty(key)

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
}
android {
    namespace = "ru.lanwash.demo"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        targetSdk = 35
        // CI передаёт -PversionCode (номер запуска workflow) и -PversionName (из тега vX.Y.Z); локально — значения ниже.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 4
        versionName = providers.gradleProperty("versionName").orNull ?: "1.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "MAPKIT_API_KEY", "\"$mapkitApiKey\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    signingConfigs {
        create("release") {
            val store = signingValue("LANWASH_KEYSTORE_FILE", "storeFile")
            if (store != null) {
                storeFile = file(store)
                storePassword = signingValue("LANWASH_KEYSTORE_PASSWORD", "storePassword")
                // sign_v1 — ключ подписи приложения (APK). upload — ключ загрузки AAB в RuStore. См. docs/RUSTORE-PUBLISH.md.
                keyAlias = signingValue("LANWASH_KEY_ALIAS", "keyAlias") ?: "sign_v1"
                keyPassword = signingValue("LANWASH_KEY_PASSWORD", "keyPassword")
            }
        }
    }
    buildTypes {
        release {
            buildConfigField("String", "API_URL", "\"$apiUrl\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Нативные библиотеки MapKit — основная часть веса. x86/x86_64 нужны только эмуляторам: в release их нет.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // Без ключа release собирается неподписанным — CI и локальная сборка без секретов не падают.
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
        }
        debug {
            buildConfigField("String", "API_URL", "\"${apiUrl.ifBlank { "http://10.0.2.2:8080" }}\"")
            // QA-сборка рядом с установленной версией: ./gradlew :app:assembleDemoDebug -PqaSuffix=.qa
            providers.gradleProperty("qaSuffix").orNull?.let { applicationIdSuffix = it }
        }
    }
    // Три приложения из одного кода. Роли, регистрацию и вход в анкету мойки задаёт объект Edition в каждом flavor.
    // demo — все четыре роли, демо-данные и кнопки демо-входа (BuildConfig.DEMO), для защиты курсовой.
    // client («LanWash») — только клиент. business («LanWash Бизнес») — владелец, сотрудник и администратор.
    flavorDimensions += "edition"
    productFlavors {
        create("demo") {
            dimension = "edition"
            applicationId = "ru.lanwash.demo"
            versionNameSuffix = "-demo"
            buildConfigField("boolean", "DEMO", "true")
        }
        // Боевые идентификаторы для RuStore. После первой публикации их нельзя менять.
        create("client") {
            dimension = "edition"
            applicationId = "ru.lanwash.app"
            buildConfigField("boolean", "DEMO", "false")
        }
        create("business") {
            dimension = "edition"
            applicationId = "ru.lanwash.business"
            buildConfigField("boolean", "DEMO", "false")
        }
    }
    sourceSets {
        // src/remote — общий код client и business: работа с сервером LanWash (RemoteLanWashRepository, оплата).
        // src/scanner — сканер QR кассира на CameraX и ML Kit; в клиентском приложении камеры нет.
        getByName("demo") { java.srcDir("src/scanner/java"); res.srcDir("src/scanner/res") }
        getByName("client") { java.srcDir("src/remote/java"); res.srcDir("src/remote/res") }
        getByName("business") { java.srcDirs("src/remote/java", "src/scanner/java"); res.srcDirs("src/remote/res", "src/scanner/res") }
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
android.applicationVariants.configureEach {
    outputs.configureEach {
        if (this is com.android.build.gradle.internal.api.ApkVariantOutputImpl) outputFileName = "lanwash-${flavorName}-${buildType.name}.apk"
    }
}
kapt { correctErrorTypes = true; arguments { arg("room.schemaLocation", "$projectDir/schemas") } }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.03.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("com.google.dagger:hilt-android:2.55")
    kapt("com.google.dagger:hilt-compiler:2.55")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    kapt("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("com.yandex.android:maps.mobile:4.19.0-full")
    implementation("com.google.zxing:core:3.5.3")
    // Сканер QR (src/scanner) — только в demo и business.
    listOf("androidx.camera:camera-camera2:1.4.2", "androidx.camera:camera-lifecycle:1.4.2", "androidx.camera:camera-view:1.4.2",
        "com.google.mlkit:barcode-scanning:17.3.0").forEach { scanner ->
        "demoImplementation"(scanner)
        "businessImplementation"(scanner)
    }
    // Работа с сервером (src/remote) — только client и business; demo живёт на устройстве.
    listOf("com.squareup.okhttp3:okhttp:4.12.0", "androidx.lifecycle:lifecycle-process:2.8.7").forEach { remote ->
        "clientImplementation"(remote)
        "businessImplementation"(remote)
    }
    // Страница оплаты открывается в Custom Tab поверх приложения.
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.exifinterface:exifinterface:1.4.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // Robolectric тянет bcprov 1.78.1 с известными уязвимостями (OSV: GHSA-574f-3g2m-x479 и др.). В APK он не попадает.
    testImplementation("org.bouncycastle:bcprov-jdk18on") { version { require("1.85") } }
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.room:room-testing:2.7.2")
    testImplementation("androidx.work:work-testing:2.10.0")
}

// Release client и business без HTTPS-адреса API собрать нельзя: приложение не сможет работать.
tasks.matching { it.name.matches(Regex("(assemble|bundle|package)(Client|Business)Release")) }.configureEach {
    doFirst {
        if (!apiUrl.startsWith("https://")) throw GradleException(
            "Не задан адрес API: LANWASH_API_URL (CI) или lanwash.api.url в local.properties, например https://api.example.ru")
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "1536m"
    maxParallelForks = 1
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    systemProperty("sun.net.client.defaultConnectTimeout", "15000")
    systemProperty("sun.net.client.defaultReadTimeout", "60000")
}
