plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.android.compose)
}

android {
    namespace = "com.utube.core.ui"
}

dependencies {
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
}
