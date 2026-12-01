import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.mushaf.android"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        // The app's id on Google Play: permanent once published.
        applicationId = "com.mushafwarsh.android"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 3
        versionName = "1.0.0"
    }

    buildFeatures {
        compose = true
    }

    // The muṣḥaf's pages, shipped so the book reads with no connection (tools/make-pages.py; KFGQPC
    // content, local only). A build without them fetches pages as they're read.
    sourceSets.getByName("main").assets.srcDir("../rendering-assets/kfgqpc/app")
    // Reciter photos with no free licence, as reciters/<id>.jpg (local only).
    sourceSets.getByName("main").assets.srcDir("../rendering-assets/local")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    // The Google Play upload key, made once by tools/make-upload-key.sh: the key file sits outside the
    // project and its details in keystore.properties here, both kept out of git. Without them
    // (another machine, a fresh clone) release builds are signed with the debug key instead.
    val upload = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) } }
    signingConfigs {
        if (upload != null) create("upload") {
            storeFile = file(upload.getProperty("storeFile"))
            storePassword = upload.getProperty("storePassword")
            keyAlias = upload.getProperty("keyAlias")
            keyPassword = upload.getProperty("keyPassword")
        }
    }

    buildTypes {
        // The build to use and share: optimised (R8) and not debuggable — Compose runs several times
        // faster than in a debug build, which matters most on older phones.
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    testImplementation(kotlin("test-junit"))
}
