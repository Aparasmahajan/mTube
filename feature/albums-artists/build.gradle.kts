plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.albumsartists"
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:download"))
}
