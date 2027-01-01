plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "online.layersync.blackdemon"
    compileSdk = 35
    defaultConfig {
        // Идентификатор опубликованной линии 28.x: обновление ставится поверх, подписка сохраняется
        applicationId = "com.blackdemon.vpn"
        minSdk = 24
        targetSdk = 35
        versionCode = 290000   // major*10000 + minor*100 + patch, как считает панель
        versionName = "29.0.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    // Подпись релиза: ключ передаётся через переменные окружения (в CI — из секретов GitHub)
    val ksFile = System.getenv("BD_KEYSTORE_FILE")
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = file(ksFile)
            storePassword = System.getenv("BD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("BD_KEY_ALIAS")
            keyPassword = System.getenv("BD_KEY_PASSWORD")
        }
    }
    buildTypes {
        // Тестовая сборка ставится рядом с рабочей и не трогает её
        debug { applicationIdSuffix = ".preview"; versionNameSuffix = "-preview" }
        release {
            isMinifyEnabled = false
            if (ksFile != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g"; it.systemProperty("roborazzi.test.record", "true"); it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") } } }
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(files("libs/libv2ray.aar"))   // Xray core (см. README)
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
