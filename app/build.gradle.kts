import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing credentials live in keystore.properties (git-ignored).
// Without that file, release builds stay unsigned instead of failing.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

android {
    namespace = "com.shelly.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.shelly.app"
        minSdk = if (providers.gradleProperty("shellyModern").orNull == "true") 31 else 26
        targetSdk = 36
        versionCode = 53
        versionName = "0.25.1"
        manifestPlaceholders["shellyLabel"] = "Shelly"
    }
    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                // minSdk is 26, so v2/v3 signatures are enough; v1 (JAR) is not needed.
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // Optional optimized preview can upgrade the separately installed debug app.
            if (providers.gradleProperty("shellyPreview").orNull == "true") {
                val separate = providers.gradleProperty("shellySideBySide").orNull == "true"
                // A different preview certificate cannot upgrade a previous .preview install.
                val aiPreview = separate && providers.gradleProperty("shellyAiPreview").orNull == "true"
                val terminalPreview = separate && providers.gradleProperty("shellyTerminalPreview").orNull == "true"
                applicationIdSuffix = when {
                    terminalPreview -> ".terminal.preview"
                    aiPreview -> ".ai.preview"
                    separate -> ".preview"
                    else -> ".debug"
                }
                if (separate) manifestPlaceholders["shellyLabel"] = when {
                    terminalPreview -> "Shelly Terminal Preview"
                    aiPreview -> "Shelly AI Preview"
                    else -> "Shelly Preview"
                }
                versionNameSuffix = "-preview.11"
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    if (providers.gradleProperty("shellyBenchmark").orNull == "true") {
        buildTypes.create("benchmark") {
            initWith(buildTypes.getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += "release"
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions.unitTests.isIncludeAndroidResources = true
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs.useLegacyPackaging = true
        // PRoot executables require native extraction. DEX can be mapped directly on Android 12+.
        if (providers.gradleProperty("shellyModern").orNull == "true") dex.useLegacyPackaging = false
    }
    packaging { resources.excludes += setOf("META-INF/versions/**", "META-INF/DEPENDENCIES") }
}
dependencies {
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation(platform("androidx.compose:compose-bom:2025.08.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    testImplementation("com.squareup.okhttp3:mockwebserver:5.1.0")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
