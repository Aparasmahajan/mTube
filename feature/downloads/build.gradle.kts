plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.downloads"
}

dependencies {
    implementation(project(":core:download"))
}
