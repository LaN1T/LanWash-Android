import java.util.Properties

val mapkitApiKey = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}.getProperty("mapkit.api.key").orEmpty()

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
        // Боевой идентификатор для RuStore. После первой публикации его нельзя менять.
        applicationId = "ru.lanwash.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "MAPKIT_API_KEY", "\"$mapkitApiKey\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        debug {
            // QA-сборка рядом с установленной версией: ./gradlew :app:assembleDemoDebug -PqaSuffix=.qa
            providers.gradleProperty("qaSuffix").orNull?.let { applicationIdSuffix = it }
        }
    }
    // Две версии из одного кода. Отличаются только начальными данными (src/demo и src/prod, SeedData)
    // и четырьмя кнопками демо-входа (BuildConfig.DEMO). Иконка demo с меткой, имя «LanWash Demo».
    flavorDimensions += "data"
    productFlavors {
        create("demo") {
            dimension = "data"
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-demo"
            buildConfigField("boolean", "DEMO", "true")
        }
        create("prod") {
            dimension = "data"
            buildConfigField("boolean", "DEMO", "false")
        }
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
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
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

tasks.withType<Test>().configureEach {
    maxHeapSize = "1536m"
    maxParallelForks = 1
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    systemProperty("sun.net.client.defaultConnectTimeout", "15000")
    systemProperty("sun.net.client.defaultReadTimeout", "60000")
}
