import com.android.build.api.variant.FilterConfiguration
import java.util.Properties
import org.gradle.api.InvalidUserDataException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

val signingPropsFile = rootProject.file("signing.properties")
val signingProps = Properties().apply {
    if (signingPropsFile.exists()) {
        signingPropsFile.inputStream().use { load(it) }
    }
}

val releaseStoreFile: String? = signingProps.getProperty("RELEASE_STORE_FILE")
    ?: System.getenv("LF_RELEASE_KEYSTORE_PATH")
val releaseStorePassword: String? = signingProps.getProperty("RELEASE_STORE_PASSWORD")
    ?: System.getenv("LF_RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = signingProps.getProperty("RELEASE_KEY_ALIAS")
    ?: System.getenv("LF_RELEASE_KEY_ALIAS")
val releaseKeyPassword: String? = signingProps.getProperty("RELEASE_KEY_PASSWORD")
    ?: System.getenv("LF_RELEASE_KEY_PASSWORD")
    ?: releaseStorePassword

// Each per-ABI APK needs its own version code (universal keeps the base one).
val abiVersionCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86_64" to 3)
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters.find { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
            abiVersionCodes[abi]?.let { output.versionCode.set(output.versionCode.getOrElse(1) * 10 + it) }
        }
    }
}

android {
    namespace = "org.leanbitlab.files2"
    compileSdk = 36
    ndkVersion = "28.0.13004108"

    defaultConfig {
        applicationId = "org.leanbitlab.files2"
        minSdk = 23
        targetSdk = 36
        versionCode = 4
        manifestPlaceholders["appLabel"] = "LeanFiles"
        versionName = "0.1.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testProguardFiles("proguard-rules-test.pro")

    }

    // One APK per phone type, plus a universal one that the verification gates measure.
    // `-Plf.debugAbi=x86_64` (or arm64-v8a) builds one split APK instead of four, for quick test builds; unset for releases.
    val singleAbi: String? = providers.gradleProperty("lf.debugAbi").orNull
    splits {
        abi {
            isEnable = true
            reset()
            include(*(singleAbi?.let { arrayOf(it) } ?: arrayOf("arm64-v8a", "armeabi-v7a", "x86_64")))
            isUniversalApk = singleAbi == null
        }
    }

    signingConfigs {
        create("release") {
            if (!releaseStoreFile.isNullOrBlank() && file(releaseStoreFile).exists()) {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    testBuildType = "release"

    buildTypes {
        // Side-by-side debug install: own package and label, no R8 or resource shrinking, so it builds much faster.
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "LeanFiles Debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
                "proguard-rules-generated.pro",
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
            // Splits do not filter the universal APK; we ship no 32-bit x86 core.
            excludes += "lib/x86/**"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.systemProperty("robolectric.enabledSdks", "34")
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

tasks.matching {
    it.name.contains("Release", ignoreCase = true) &&
        (it.name.startsWith("validateSigning") || it.name.startsWith("package"))
}.configureEach {
    doFirst {
        val missing = mutableListOf<String>()
        if (releaseStoreFile.isNullOrBlank()) {
            missing.add("RELEASE_STORE_FILE / LF_RELEASE_KEYSTORE_PATH")
        } else if (!file(releaseStoreFile).exists()) {
            missing.add("Keystore file not found at '$releaseStoreFile'")
        }
        if (releaseStorePassword.isNullOrBlank()) {
            missing.add("RELEASE_STORE_PASSWORD / LF_RELEASE_KEYSTORE_PASSWORD")
        }
        if (releaseKeyAlias.isNullOrBlank()) {
            missing.add("RELEASE_KEY_ALIAS / LF_RELEASE_KEY_ALIAS")
        }
        if (missing.isNotEmpty()) {
            throw InvalidUserDataException(
                "Release signing configuration missing or invalid for task '${name}'.\n" +
                "Missing requirements: ${missing.joinToString(", ")}\n" +
                "Configure signing.properties (gitignored) or set environment variables before running release tasks."
            )
        }
    }
}
