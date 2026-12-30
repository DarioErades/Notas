import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val secretos = Properties().apply {
    rootProject.file("notas.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// Sin notas.properties: usuario "demo" con PIN 0000
val usuarioDemo = "demo:Demo:4F6BED:fb8c2d5574fe1d28ea42ee0467958f6a77376d93cb0a895bedd72045e2ba8281"

android {
    namespace = "es.darioerades.notas"
    compileSdk = 35

    defaultConfig {
        applicationId = "es.darioerades.notas"
        minSdk = 26
        targetSdk = 35
        versionCode = 71
        versionName = "71"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        buildConfigField("String", "SERVIDOR", "\"${secretos.getProperty("servidor", "")}\"")
        buildConfigField("String", "TOKEN", "\"${secretos.getProperty("token", "")}\"")
        buildConfigField("String", "USUARIOS", "\"${secretos.getProperty("usuarios", usuarioDemo)}\"")
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("firma.jks")
            storePassword = secretos.getProperty("claveFirma")
            keyAlias = "notas"
            keyPassword = secretos.getProperty("claveFirma")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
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
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
}
