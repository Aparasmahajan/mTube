plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.musicplayer"
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:download"))
    implementation(libs.androidx.activity.compose)
}
