plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.trafik.chat"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.trafik.chat"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0.0"
    }
}
dependencies {
    implementation(files("libs/wabridge.aar"))
}
