plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

val cmp = "1.12.2"

// Version + Update-Adresse aus gradle.properties → de.bison.kochbuch.BuildInfo
val appVersion = providers.gradleProperty("kochbuch.version").get()
val appVersionCode = providers.gradleProperty("kochbuch.versionCode").get()
val updateUrl = providers.gradleProperty("kochbuch.updateUrl").getOrElse("")
val buildInfoDir = layout.buildDirectory.dir("generated/buildinfo")
val generateBuildInfo by tasks.registering {
    inputs.property("version", appVersion); inputs.property("code", appVersionCode); inputs.property("url", updateUrl)
    outputs.dir(buildInfoDir)
    doLast {
        val f = buildInfoDir.get().file("de/bison/kochbuch/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText(
            "package de.bison.kochbuch\n\n/** Automatisch erzeugt aus gradle.properties. */\nobject BuildInfo {\n" +
                "    const val VERSION = \"$appVersion\"\n    const val VERSION_CODE = $appVersionCode\n" +
                "    const val UPDATE_URL = \"$updateUrl\"\n}\n"
        )
    }
}
val forWindows = providers.gradleProperty("kochbuch.targetOs").getOrElse("") == "windows"

kotlin {
    android {
        namespace = "de.bison.kochbuch.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 26
    }
    jvm("desktop")
    jvmToolchain(21)

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation("org.jetbrains.compose.runtime:runtime:$cmp")
                implementation("org.jetbrains.compose.foundation:foundation:$cmp")
                implementation("org.jetbrains.compose.ui:ui:$cmp")
                implementation("org.jetbrains.compose.material3:material3:1.9.0")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            }
        }
        val jvmShared by creating {
            dependsOn(commonMain)
            kotlin.srcDir(generateBuildInfo)
            dependencies {
                implementation("com.squareup.okhttp3:okhttp:4.12.0")
                implementation("org.jsoup:jsoup:1.24.1")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            }
        }
        val androidMain by getting { dependsOn(jvmShared) }
        val desktopMain by getting {
            dependsOn(jvmShared)
            dependencies {
                implementation(if (forWindows) compose.desktop.windows_x64 else compose.desktop.currentOs)
                // Text aus Kassenbon-PDFs (Android: pdfbox-android)
                implementation("org.apache.pdfbox:pdfbox:3.0.8")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.compose.ui:ui-test:1.12.2")
            }
        }
    }
}
