plugins {
    alias(libs.plugins.utube.android.application)
    alias(libs.plugins.utube.android.compose)
    alias(libs.plugins.utube.hilt)
}

android {
    namespace = "com.utube.video"

    defaultConfig {
        applicationId = "com.utube.video"
        versionCode = 1
        versionName = "0.1.0"
    }
}

// Robolectric's Android framework jar, from Gradle's cache; see core/player/build.gradle.kts.
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }

android.testOptions.unitTests {
    isIncludeAndroidResources = true
    all { test ->
        test.systemProperty("robolectric.offline", "true")
        // The app under test must behave the same with and without a connection.
        listOf("http", "https").forEach { scheme ->
            test.systemProperty("$scheme.proxyHost", "127.0.0.1")
            test.systemProperty("$scheme.proxyPort", "9")
        }
        test.maxHeapSize = "1g"
        test.inputs.files(robolectricSdk)
        test.doFirst { test.systemProperty("robolectric.dependency.dir", robolectricSdk.singleFile.parentFile.absolutePath) }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:extractor"))
    implementation(project(":core:player"))
    implementation(project(":core:download"))
    implementation(project(":core:network"))

    implementation(project(":feature:home"))
    implementation(project(":feature:search"))
    implementation(project(":feature:watch"))
    implementation(project(":feature:channel"))
    implementation(project(":feature:subscriptions"))
    implementation(project(":feature:library"))
    implementation(project(":feature:downloads"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:shorts"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(project(":core:testing"))
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    robolectricSdk(libs.robolectric.androidAll)
}
