plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.player"
    // The car's menu is tested with its texts and icons.
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Robolectric's Android framework jar, fetched and cached by Gradle instead of by Robolectric at
// test time (the Docker build has no persistent ~/.m2).
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }

android.testOptions.unitTests.all { test ->
    // Live tests hit YouTube and are skipped unless run with -PliveTests=true.
    test.systemProperty("utube.liveTests", providers.gradleProperty("liveTests").getOrElse("false"))
    test.systemProperty("robolectric.offline", "true")
    test.inputs.files(robolectricSdk)
    test.doFirst { test.systemProperty("robolectric.dependency.dir", robolectricSdk.singleFile.parentFile.absolutePath) }
    test.maxHeapSize = "1g"
    test.testLogging { events("passed", "skipped", "failed"); showStandardStreams = true }
}

dependencies {
    // PlaybackController takes extractor models and exposes a media3 Player.
    api(project(":core:extractor"))
    api(libs.media3.common)
    api(libs.kotlinx.coroutines.android)

    implementation(project(":core:network"))
    // Settings, and the music library that controllers rate songs in.
    api(project(":core:data"))
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.session)

    testImplementation(project(":core:testing"))
    testImplementation(libs.robolectric)
    robolectricSdk(libs.robolectric.androidAll)
}
