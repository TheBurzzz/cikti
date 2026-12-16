import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// İmza bilgileri projeye girmez: yayinla.sh, gizli cikti-anahtar deposundan imza.properties üretir.
val imza = Properties().apply {
    val dosya = rootProject.file("imza.properties")
    if (dosya.exists()) dosya.inputStream().use { load(it) }
}
val imzaVar = imza.getProperty("storeFile") != null

android {
    namespace = "com.cikti.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.cikti.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 11
        versionName = "2.0"
    }

    signingConfigs {
        create("yayin") {
            if (imzaVar) {
                storeFile = file(imza.getProperty("storeFile"))
                storePassword = imza.getProperty("storePassword")
                keyAlias = imza.getProperty("keyAlias")
                keyPassword = imza.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (imzaVar) signingConfig = signingConfigs.getByName("yayin")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Bilgisayarla eşleştirmede QR okuma (Google'ın kod okuyucusu; kamera izni gerekmez).
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // Belge tarama (Google'ın tarayıcı ekranı: kenar bulma, kırpma, döndürme; galeriye kaydetmez, kamera izni gerekmez).
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
