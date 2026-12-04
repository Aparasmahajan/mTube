plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.download"
}

// Offline downloads: format choice, chunked fetching, muxing (MediaMuxer), the Room index and the
// WorkManager worker that ties them together.
dependencies {
    api(project(":core:data"))
    // Songs are downloaded from, and played back as, the music player's tracks.
    api(project(":core:player"))
    implementation(project(":core:network"))

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.ktx)

    testImplementation(project(":core:testing"))
    testImplementation(libs.okhttp.mockwebserver)
}
