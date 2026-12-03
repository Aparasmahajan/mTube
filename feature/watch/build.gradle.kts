plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.watch"
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:download"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.media3.ui)
}
