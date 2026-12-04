plugins {
    alias(libs.plugins.utube.android.application)
    alias(libs.plugins.utube.android.compose)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.music"

    defaultConfig {
        applicationId = "com.utube.music"
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:player"))
    // Offline songs; also provides the player's OfflineAudio binding.
    implementation(project(":core:download"))
    implementation(project(":core:network"))

    implementation(project(":feature:music-home"))
    implementation(project(":feature:music-player"))
    implementation(project(":feature:lyrics"))
    implementation(project(":feature:albums-artists"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.network.okhttp)
}
