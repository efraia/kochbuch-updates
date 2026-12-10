plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "de.bison.kochbuch"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "de.bison.kochbuch"
        minSdk = 26
        targetSdk = 37
        versionCode = providers.gradleProperty("kochbuch.versionCode").get().toInt()
        versionName = providers.gradleProperty("kochbuch.version").get()
        // Nur echte Handy-Architekturen (ML-Kit-Modelle sind sonst für jede ABI doppelt drin)
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a") }
    }
    // Familien-Schlüssel: Updates lassen sich nur mit DEMSELBEN Schlüssel installieren – gut sichern!
    signingConfigs {
        create("familie") {
            storeFile = rootProject.file("packaging/signing/kochbuch.keystore")
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("familie") }
        debug { signingConfig = signingConfigs.getByName("familie") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    packaging { resources { excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") } }
}
dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.work:work-runtime:2.11.2")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("org.jetbrains.compose.ui:ui:1.12.2")
    implementation("org.jetbrains.compose.runtime:runtime:1.12.2")
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Barcode + Texterkennung: gebündelte Modelle, funktionieren ohne Google-Play-Dienste
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Text aus Kassenbon-PDFs
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    val camerax = "1.7.0"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
}
