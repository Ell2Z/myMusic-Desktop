plugins {
    kotlin("jvm") version "2.4.20"
    id("org.jetbrains.compose") version "1.13.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
    kotlin("plugin.serialization") version "2.4.20"
}

group = "com.github.ell2z.mymusic"
version = "0.1.2"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("org.mozilla:rhino:1.8.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.openjfx:javafx-base:21.0.6:win")
    implementation("org.openjfx:javafx-graphics:21.0.6:win")
    implementation("org.openjfx:javafx-media:21.0.6:win")
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    application {
        mainClass = "MainKt"

        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe,
            )
            packageName = "myMusic"
            packageVersion = "0.1.2"
            description = "A desktop music client inspired by myMusic"
            vendor = "Ell2Z"
            windows {
                iconFile.set(project.file("src/main/resources/windows-icon.ico"))
                menuGroup = "myMusic"
                upgradeUuid = "9B8A3F52-5D4A-4E2B-8D9A-7B4F3E2C1A60"
                perUserInstall = true
                dirChooser = true
            }
        }
    }
}
