import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

// The Windows app (it also runs on macOS and Linux, for testing): the Android app's Compose screens
// brought to the desktop, over the same shared core.
kotlin {
    jvm("desktop")
    sourceSets {
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(project(":shared"))
            implementation(compose.desktop.currentOs)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.jlayer)
        }
    }
}

// The app's content — the Qur'an text and data, the Warsh font, the 604 pages and the reciter photos
// — is local only (never in git): gathered from where the other apps take it into one folder that
// ships beside the program (`resources` below, read at run time from compose.application.resources.dir).
val appContent = layout.buildDirectory.dir("app-content/common")
val gatherContent by tasks.registering(Sync::class) {
    from("../androidApp/src/main/assets") { include("*.txt", "*.tsv", "fonts/**") }
    from("../rendering-assets/kfgqpc/app") { include("pages/**") }
    from("../rendering-assets/local") { include("reciters/**") }
    into(appContent)
    // On a machine without the local content (the Windows build on GitHub), it's unpacked there instead.
    onlyIf { file("../androidApp/src/main/assets/quran-warsh.txt").exists() }
}

compose.desktop {
    application {
        mainClass = "com.mushaf.desktop.MainKt"
        jvmArgs += listOf("-Xmx1g")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg)
            packageName = "MushafWarsh"
            packageVersion = "1.0.0"
            // The installer's own names are in Latin letters: Windows' jpackage reads them in a Western
            // code page and an .msi can't hold Arabic there. The app itself is «مصحف ورش» throughout.
            description = "Mushaf Warsh"
            vendor = "Mushaf Warsh"
            appResourcesRootDir.set(layout.buildDirectory.dir("app-content"))
            // SQLite over JDBC, and the system's sound for recitation.
            modules("java.sql", "java.desktop", "java.prefs")
            windows {
                menuGroup = "Mushaf Warsh"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Stays the same for every version, so a new installer upgrades the old one.
                upgradeUuid = "6a0f3a52-9d3e-4c43-8f0e-2b6f2f7d5a11"
                iconFile.set(project.file("icons/app.ico"))
            }
            macOS {
                bundleID = "com.mushafwarsh.desktop"
                iconFile.set(project.file("icons/app.icns"))
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" || it.name == "run" || it.name.startsWith("package") || it.name.startsWith("create") }
    .configureEach { dependsOn(gatherContent) }
