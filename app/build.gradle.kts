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
    compileSdk = 35
    defaultConfig {
        applicationId = "com.shelly.app"
        minSdk = 26; targetSdk = 35
        versionCode = 36
        versionName = "0.22.0"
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
                versionNameSuffix = "-preview.1"
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions.unitTests.isIncludeAndroidResources = true
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { jniLibs.useLegacyPackaging = true }
    packaging { resources.excludes += setOf("META-INF/versions/**", "META-INF/DEPENDENCIES") }
}
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
