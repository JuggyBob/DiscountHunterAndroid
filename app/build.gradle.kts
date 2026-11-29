import java.io.File
import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// ---------------------------------------------------------------------------------------------
// Release signing
//
// Release builds must be signed with a real release key. A clean checkout has no keystore, so
// `assembleRelease` now fails with an explicit message rather than silently shipping an APK signed
// with the shared debug key. Debug builds are unaffected and still work out of the box.
// ---------------------------------------------------------------------------------------------
val keystoreProperties: Properties? = rootProject.file("keystore.properties")
    .takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

fun secret(key: String): String? =
    keystoreProperties?.getProperty(key)?.takeIf { it.isNotBlank() }
        ?: System.getenv(key)?.takeIf { it.isNotBlank() }

val releaseStoreFile: File? = (secret("STORE_FILE") ?: secret("KEYSTORE_PATH"))?.let { path ->
    File(path).takeIf { it.exists() } ?: rootProject.file(path).takeIf { it.exists() }
}

/** Everything `assembleRelease` needs in order to sign with the release key. */
val hasReleaseSigning = releaseStoreFile != null &&
    secret("STORE_PASSWORD") != null &&
    secret("KEY_PASSWORD") != null

android {
    namespace = "com.discounthunter.android"

    // Platform android-36.1 is what this environment installs.
    compileSdk { version = release(36) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.discounthunter.android"
        minSdk = 24
        targetSdk = 36
        // Must be higher than any build already installed on a user's device, or the install is
        // refused as a downgrade. The device this was built against had 1.0.1-release at code 7.
        versionCode = 11
        versionName = "1.2.0-release"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = secret("STORE_PASSWORD")
                keyAlias = secret("KEY_ALIAS") ?: "upload"
                keyPassword = secret("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Never fall back to the debug key for a release build. When no release signing
            // config exists the assembleRelease guard below fails the build with a clear reason.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        // The app uses java.time throughout (LocalDate for the day strip, Instant/ZoneId for the
        // giveaway schedule), and those types only exist from API 26. minSdk is 24, so without
        // desugaring the app would compile cleanly and then crash on Android 7.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        // BuildConfig carries the version name shown on the Settings screen.
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/AL2.0",
                "/META-INF/LGPL2.1",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/*.kotlin_module",
            )
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    lint {
        abortOnError = true
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion")
    }
}

// A release APK signed with the debug key is not a release build. Fail early and with a useful
// message instead of producing one that looks publishable but carries the wrong identity.
tasks.matching { it.name == "assembleRelease" }.configureEach {
    doFirst {
        if (!hasReleaseSigning) {
            throw GradleException(
                "assembleRelease requires release signing. Provide keystore.properties with " +
                    "STORE_FILE, STORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD (or the equivalent " +
                    "environment variables). Debug builds are unaffected.",
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    // The background check. WorkManager is the officially supported way to do work that must
    // survive the app being closed, and it reschedules itself after a reboot.
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
