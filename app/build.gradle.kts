import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.az100eq"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.az100eq"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }

    // Release signing: keystore.properties next to settings.gradle.kts (never committed) with storeFile,
    // storePassword, keyAlias and keyPassword. Without it, release builds come out unsigned.
    val keystoreFile = rootProject.file("keystore.properties")
    val releaseSigning = if (keystoreFile.exists()) signingConfigs.create("release") {
        val k = Properties().apply { keystoreFile.inputStream().use { load(it) } }
        storeFile = rootProject.file(k.getProperty("storeFile"))
        storePassword = k.getProperty("storePassword")
        keyAlias = k.getProperty("keyAlias")
        keyPassword = k.getProperty("keyPassword")
    } else null

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = releaseSigning
        }
        // With a release key set up, debug builds use it too, so a debug build and the release APK can install
        // over each other (keeping the app's data). Without one, debug builds use Android's usual debug key.
        debug {
            if (releaseSigning != null) signingConfig = releaseSigning
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }

    // Presets shipped with the app: presets/*.toml, copied into the app's assets at build time.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/presetAssets"))
    testOptions { unitTests.all { it.systemProperty("az100.root", rootProject.file("testdata").absolutePath) } }
}

val copyPresets by tasks.registering(Copy::class) {
    from(rootProject.file("presets")) { include("*.toml") }
    into(layout.buildDirectory.dir("generated/presetAssets/presets"))
}
tasks.named("preBuild") { dependsOn(copyPresets) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
