import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.daiassistant.dkmxpq"
    minSdk = 29
    targetSdk = 36

    val versionProps = Properties().apply {
      val propsFile = rootProject.file("version.properties")
      if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
      }
    }
    val propMajor = versionProps.getProperty("VERSION_MAJOR")?.trim().orEmpty().ifBlank { "1" }
    val propMinor = versionProps.getProperty("VERSION_MINOR")?.trim().orEmpty().ifBlank { "1" }
    val propPatch = versionProps.getProperty("VERSION_PATCH")?.trim().orEmpty().ifBlank { "0" }
    val baseVersionCode = versionProps.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 110
    val baseVersionName = "$propMajor.$propMinor.$propPatch"
    val releaseChannel = versionProps.getProperty("RELEASE_CHANNEL")?.trim().orEmpty().ifBlank { "stable" }
    val releaseSummary = versionProps.getProperty("RELEASE_SUMMARY")?.trim().orEmpty()
      .ifBlank { "D.A.I autonomous Android assistant release" }
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")

    val ciRunNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
    val resolvedVersionCode = System.getenv("DAI_VERSION_CODE")?.toIntOrNull()
      ?: ciRunNum?.let { baseVersionCode + it }
      ?: baseVersionCode
    val resolvedVersionName = System.getenv("DAI_VERSION_NAME")?.takeIf { it.isNotBlank() }
      ?: ciRunNum?.let { "$baseVersionName.$it" }
      ?: baseVersionName
    val resolvedGithubRepo = System.getenv("GITHUB_REPOSITORY")
      ?.takeIf { it.contains("/") }
      ?: "dikacodefx/D-AI"
    val resolvedCommitSha = System.getenv("GITHUB_SHA")
      ?.trim()
      ?.take(7)
      ?.takeIf { it.isNotBlank() }
      ?: "local"
    val resolvedBuildDateUtc = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
      .withZone(ZoneOffset.UTC)
      .format(Instant.now())

    versionCode = resolvedVersionCode
    versionName = resolvedVersionName
    buildConfigField("String", "DEFAULT_GITHUB_REPO", "\"$resolvedGithubRepo\"")
    buildConfigField("String", "RELEASE_CHANNEL", "\"$releaseChannel\"")
    buildConfigField("String", "RELEASE_SUMMARY", "\"$releaseSummary\"")
    buildConfigField("String", "GIT_COMMIT_SHA", "\"$resolvedCommitSha\"")
    buildConfigField("String", "BUILD_DATE_UTC", "\"$resolvedBuildDateUtc\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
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
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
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
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.mlkit.text.recognition)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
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
