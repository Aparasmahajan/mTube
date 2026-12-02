plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.data"
}

dependencies {
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
}
