plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.musichome"
}

dependencies {
    implementation(project(":core:player"))
    implementation(libs.media3.ui)
}
