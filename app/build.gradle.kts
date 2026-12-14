import java.io.File
import java.util.Properties
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Release signing secrets come from git-ignored keystore.properties or env vars
// (STORE_FILE/KEYSTORE_PATH, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD), so the
// release key itself never enters the repo. assembleRelease hard-fails below
// when no real release key is configured; debug builds are unaffected.
val keystoreProperties = Properties().apply {
  val propertiesFile = rootProject.file("keystore.properties")
  if (propertiesFile.exists()) propertiesFile.inputStream().use { load(it) }
}

fun releaseSecret(key: String): String? =
  keystoreProperties.getProperty(key)?.takeIf { it.isNotBlank() }
    ?: System.getenv(key)?.takeIf { it.isNotBlank() }

val releaseStorePath: String? =
  releaseSecret("KEYSTORE_PATH") ?: releaseSecret("STORE_FILE")

val hasReleaseSigning: Boolean =
  releaseStorePath != null &&
    File(releaseStorePath).exists() &&
    releaseSecret("STORE_PASSWORD") != null &&
    releaseSecret("KEY_PASSWORD") != null

android {
  namespace = "com.discounthunter.android"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
        applicationId = "com.discounthunter.android"
    minSdk = 24
    targetSdk = 36
    // 13 > 12 (published 2.0.0, the latest public release), so 2.0.1 installs
    // as an update over every Discount Hunter build already out there. namespace
    // and applicationId are identical to the published 2.0.0 tag.
    versionCode = 13
    versionName = "2.0.1"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseStorePath!!)
        storePassword = releaseSecret("STORE_PASSWORD")
        keyAlias = releaseSecret("KEY_ALIAS") ?: "key0"
        keyPassword = releaseSecret("KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Standard auto-generated debug key for local development.
    }
  }
  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

if (!hasReleaseSigning) {
  val requireSigning = tasks.register("requireReleaseSigning") {
    description = "Fails assembleRelease/bundleRelease unless a real release key is configured."
    doLast {
      throw GradleException(
        "assembleRelease requires release signing. Provide keystore.properties with " +
          "STORE_FILE, STORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD (or the equivalent env vars). " +
          "Debug builds are unaffected."
      )
    }
  }
  // configureEach (not tasks.named) so the guard also works in unsigned CI
  // checkouts where variant tasks are not created at configuration time.
  tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") dependsOn(requireSigning)
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  coreLibraryDesugaring(libs.desugar.jdk.libs)
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation("org.json:json:20240303")
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
