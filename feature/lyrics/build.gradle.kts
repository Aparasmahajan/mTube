plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.lyrics"
}

dependencies {
    // Follows the music player's current song and position.
    implementation(project(":core:player"))
}
