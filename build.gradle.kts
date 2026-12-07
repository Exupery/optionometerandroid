plugins {
    alias(libs.plugins.android.application) apply false
    // Declaring a Kotlin plugin here also pins the Kotlin version that
    // AGP's built-in Kotlin support uses for the app module.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
