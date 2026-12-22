import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

// One place for the version: the VERSION file in the repo root.
val appVersion = rootProject.file("VERSION").readText().trim()
val (major, minor, patch) = appVersion.substringBefore('-').split('.').map { it.toInt() }

// Optional release key. Without key.properties the release build is signed with the debug key.
val keyFile = rootProject.file("key.properties")
val key = Properties().apply { if (keyFile.exists()) keyFile.inputStream().use { load(it) } }

android {
    namespace = "com.leanderdlima.wayback"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.leanderdlima.wayback"
        minSdk = 26
        targetSdk = 36
        versionCode = major * 10000 + minor * 100 + patch
        versionName = appVersion
    }

    // "stable" is WAYBACK. "dev" is WAYBACK DEV: the same app plus a test bench, installed beside it with its own data.
    flavorDimensions += "kind"
    productFlavors {
        create("stable") { dimension = "kind" }
        create("dev") { dimension = "kind"; applicationIdSuffix = ".dev"; versionNameSuffix = "-dev" }
    }

    signingConfigs {
        if (keyFile.exists()) create("release") {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // No dependency blob in the APK (F-Droid rejects it, and nobody needs it).
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions.unitTests.isIncludeAndroidResources = true
    lint { warningsAsErrors = false; abortOnError = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } // so a failure on GitHub says why
    if (!project.hasProperty("live")) exclude("**/LiveTest*")
    systemProperty("robolectric.pixelCopyRenderMode", "hardware")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core:1.17.0")
    implementation("com.google.zxing:core:3.5.3") // draws QR codes, and only that: nothing is scanned here
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.52.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.52.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
