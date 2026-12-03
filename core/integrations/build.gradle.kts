plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.utube.core.integrations"
}

// Optional third-party services: SponsorBlock (skip segments) and Return YouTube Dislike (votes).
dependencies {
    implementation(project(":core:network"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.okhttp.mockwebserver)
}
