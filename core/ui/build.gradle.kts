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
    api(libs.coil.compose)
    // Shared components render the extractor's list models (VideoSummary, ChannelSummary…).
    implementation(project(":core:extractor"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
}
