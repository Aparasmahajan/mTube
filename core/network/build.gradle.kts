plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.network"
}

dependencies {
    api(libs.okhttp)
}
