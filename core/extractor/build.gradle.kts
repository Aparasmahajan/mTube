plugins {
    alias(libs.plugins.utube.android.library)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.core.extractor"

    testOptions {
        unitTests.all {
            // Live tests hit YouTube and are skipped unless run with -PliveTests=true.
            it.systemProperty("utube.liveTests", providers.gradleProperty("liveTests").getOrElse("false"))
            it.testLogging { events("passed", "skipped", "failed"); showStandardStreams = true }
        }
    }
}

dependencies {
    implementation(project(":core:network"))
    implementation(libs.newpipe.extractor)
    implementation(libs.kotlinx.coroutines.android)
    // YouTube Music's InnerTube API (music/) is parsed as a JSON tree.
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.okhttp.mockwebserver)
}
