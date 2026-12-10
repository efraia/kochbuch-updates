plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":shared"))
    implementation(
        if (providers.gradleProperty("kochbuch.targetOs").getOrElse("") == "windows") compose.desktop.windows_x64
        else compose.desktop.currentOs
    )
    // Dispatchers.Main für Desktop (Swing-Thread)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
}
compose.desktop {
    application {
        mainClass = "de.bison.kochbuch.MainKt"
        nativeDistributions {
            packageName = "Kochbuch"
            packageVersion = providers.gradleProperty("kochbuch.version").get()
            modules("java.net.http", "java.desktop", "java.logging", "java.xml", "jdk.crypto.ec", "jdk.unsupported")
        }
    }
}
