plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.data"
}

dependencies {
    // Repositories sit on top of the extractor and expose its models.
    api(project(":core:extractor"))
    // SkipSegment and VoteCounts are part of IntegrationsRepository's API.
    api(project(":core:integrations"))
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(project(":core:testing"))
    testImplementation(libs.okhttp)
}
