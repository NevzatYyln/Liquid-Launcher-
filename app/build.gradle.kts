plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.liquidlauncher"
    compileSdk = 37                       // 36'da bağımlılık hatası çıkarsa 36 yapıp dene

    defaultConfig {
        applicationId = "com.example.liquidlauncher"
        minSdk = 33                       // lens/kırılma efekti (AGSL) için gerekli
        targetSdk = 36                    // Android 16
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Kendi anahtarın yok: debug anahtarıyla imzala, telefona kurulabilsin
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // Liquid Glass efekti
    implementation("io.github.kyant0:backdrop:1.0.6")
}
