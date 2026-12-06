plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.iptv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.iptv"
        minSdk = 24
        targetSdk = 34
        // Her derlemede artan sürüm kodu: güncelleme olarak üstüne yüklenebilsin
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.9-beta1"   // her teslimde elle artırılır (1.0.4 -> 1.0.5 ...)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Sabit imza: anahtar repoda tutulmaz, GitHub Secrets'tan gelir (KEYSTORE_PATH / KEYSTORE_PASSWORD).
    // Ortam değişkeni yoksa (yerel derleme) otomatik debug anahtarı kullanılır.
    val ksPath = System.getenv("KEYSTORE_PATH")
    if (ksPath != null) {
        signingConfigs {
            create("fixed") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "tuffstream"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        // Debug türü de optimize (R8) ve debuggable=false derlenir: Compose çok daha akıcı çalışır.
        // İmza: otomatik debug anahtarı (doğrudan yüklenebilir APK).
        debug {
            if (ksPath != null) signingConfig = signingConfigs.getByName("fixed")
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (ksPath != null) signingConfigs.getByName("fixed") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.foundation:foundation:1.10.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-session:1.3.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Cam / mercek efekti (Kyant0, Apache-2.0): GraphicsLayer tabanlı arka plan yakalama
    implementation("io.github.kyant0:backdrop:1.0.6")
    // Dahili oynatıcı: libVLC (LGPL 2.1)
    implementation("org.videolan.android:libvlc-all:3.6.0")
}
