import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Подпись релиза: android/keystore.properties (создаёт scripts/build_app.sh)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "online.blackdemon.app"
    compileSdk = 35
    testOptions { unitTests { isIncludeAndroidResources = true } }

    defaultConfig {
        applicationId = "online.blackdemon.app"
        minSdk = 26
        targetSdk = 35
        // Версия: в CI versionCode = номер сборки (BD_VERSION_CODE), локально — 1.
        // Автообновление ставит сборку, только если её versionCode больше установленного.
        // Видимая версия — BD_VERSION_NAME (в CI задаётся в build-apk.yml, сейчас 0.7).
        val code = (System.getenv("BD_VERSION_CODE") ?: "1").toInt()
        versionCode = code
        versionName = System.getenv("BD_VERSION_NAME") ?: "0.7"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        create("release") {
            if (keyProps.isNotEmpty()) {
                storeFile = file(keyProps["storeFile"] as String)
                storePassword = keyProps["storePassword"] as String
                keyAlias = keyProps["keyAlias"] as String
                keyPassword = keyProps["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keyProps.isNotEmpty()) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    // Ядро Xray-core (AndroidLibXrayLite, libv2ray.aar) — scripts/build_xray_libs.sh кладёт в android/app/libs/.
    // tun2socks (libhev-socks5-tunnel.so) — тот же скрипт кладёт в src/main/jniLibs/<abi>/.
    implementation(files("libs/libv2ray.aar"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Тесты: разбор подписки и генерация конфигов (CI проверяет их настоящими Xray и sing-box)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // Снимки экранов (только debug): Robolectric рисует настоящий Compose без телефона
    testDebugImplementation("org.robolectric:robolectric:4.14.1")
    testDebugImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testDebugImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
