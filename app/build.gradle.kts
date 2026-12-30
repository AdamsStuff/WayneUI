import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Local-only settings (never committed), e.g. the release keystore for builds on your own computer.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Release signing: GitHub Actions passes these as environment variables (from repo secrets);
// on your computer they come from local.properties. Every APK must be signed with the same key,
// or Android refuses to install an update over Wayne's current copy.
fun signing(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(prop)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signing("WAYNE_KEYSTORE", "release.storeFile")

android {
    namespace = "app.waynephone"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.waynephone"
        minSdk = 31
        targetSdk = 35
        // Each GitHub build gets a higher number, so a new APK installs over the old one.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
        // Where WayneUI looks for an update from family (data/Updater.kt, README "Sending an update"): a private repo
        // with only the APKs. The key is a GitHub token that can only read that repo, as anyone with the APK can find it.
        buildConfigField("String", "UPDATE_URL", "\"https://api.github.com/repos/AdamsStuff/WayneUI-releases/releases/tags/wayne\"")
        buildConfigField("String", "UPDATE_KEY", "\"${signing("UPDATE_KEY", "update.key").orEmpty()}\"")
        // Screen tests (app/src/androidTest), run on an emulator by .github/workflows/ui-tests.yml.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions {
        animationsDisabled = true
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = signing("WAYNE_KEYSTORE_PASSWORD", "release.storePassword")
                keyAlias = signing("WAYNE_KEY_ALIAS", "release.keyAlias")
                keyPassword = signing("WAYNE_KEY_PASSWORD", "release.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // The emulator's name for the computer it runs on: .github/scripts/update-test.sh serves an update there.
            buildConfigField("String", "UPDATE_URL", "\"http://10.0.2.2:8123/release.json\"")
            buildConfigField("String", "UPDATE_KEY", "\"test-key\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a release key (e.g. a quick local build) fall back to the debug key.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation("junit:junit:4.13.2")
    // The real org.json, so unit tests can run the tile save/load code off the phone.
    testImplementation("org.json:json:20240303")

    // Screen tests on an emulator: tap through every screen, check nothing crashes or gets stuck.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
