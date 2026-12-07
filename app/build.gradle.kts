plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The Market Data API token is read from the git-ignored .marketdataapitoken
// file in the project root and compiled into BuildConfig. It never goes into
// source control, but anyone with the built APK could extract it, so the APK
// must not be shared or published.
val marketDataApiToken: String = providers
    .fileContents(rootProject.layout.projectDirectory.file(".marketdataapitoken"))
    .asText
    .map { it.lineSequence().firstOrNull { line -> line.isNotBlank() }?.trim().orEmpty() }
    .orElse("")
    .get()

android {
    namespace = "com.optionometer.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.optionometer.android"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "MARKETDATA_API_TOKEN", "\"$marketDataApiToken\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Personal-use app: sign release builds with the debug keystore so
            // there is only one key to back up, and debug/release builds can
            // replace each other on the phone without uninstalling.
            signingConfig = signingConfigs.getByName("debug")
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

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit4)
}
