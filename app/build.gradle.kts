import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Release identity comes from the tracked version.properties file. applicationId never changes.
val versionProps = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val spottonVersionCode: Int = versionProps.getProperty("versionCode").trim().toInt()
val spottonVersionName: String = versionProps.getProperty("versionName").trim()

// Release signing comes only from the permanent release keystore through environment variables.
// There is no debug-key fallback for release builds.
val releaseKeystorePath: String? =
    System.getenv("KEYSTORE_PATH") ?: providers.gradleProperty("spotton.release.keystore").orNull
val releaseKeystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("KEY_ALIAS")
val releaseKeyPassword: String? = System.getenv("KEY_PASSWORD")
val releaseSigningReady: Boolean =
    !releaseKeystorePath.isNullOrBlank() &&
        !releaseKeystorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

val releaseTaskRequested = gradle.startParameter.taskNames.any { task ->
    task.contains("Release", ignoreCase = true) &&
        (
            task.contains("assemble", ignoreCase = true) ||
                task.contains("bundle", ignoreCase = true) ||
                task.contains("package", ignoreCase = true)
        )
}
if (releaseTaskRequested && !releaseSigningReady) {
    throw GradleException(
        "Release signing is not configured. Set KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD. " +
            "Release builds never fall back to debug or ephemeral keys.",
    )
}

android {
    namespace = "com.daemonlogic.spotton"
    compileSdk = 36

    defaultConfig {
        // Immutable application identity. Never add a suffix or flavor to this value.
        applicationId = "com.daemonlogic.spotton"
        minSdk = 26
        targetSdk = 36
        versionCode = spottonVersionCode
        versionName = spottonVersionName
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }
}

dependencies {
    implementation(project(":core-domain"))
    implementation(project(":core-data"))
    implementation(project(":core-binance"))
    implementation(project(":core-ml"))
    implementation(project(":core-storage"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
