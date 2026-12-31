plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.utube.core.data"
}

// Robolectric's Android framework jar, from Gradle's cache; see core/player/build.gradle.kts.
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }

android.testOptions.unitTests.all { test ->
    test.systemProperty("robolectric.offline", "true")
    test.inputs.files(robolectricSdk)
    test.doFirst { test.systemProperty("robolectric.dependency.dir", robolectricSdk.singleFile.parentFile.absolutePath) }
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
    testImplementation(libs.robolectric)
    robolectricSdk(libs.robolectric.androidAll)
}
