plugins {
    alias(libs.plugins.utube.android.feature)
}

android {
    namespace = "com.utube.feature.watch"
}

// Robolectric's Android framework jar, from Gradle's cache; see core/player/build.gradle.kts.
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }

android.testOptions.unitTests {
    isIncludeAndroidResources = true
    all { test ->
        test.systemProperty("robolectric.offline", "true")
        test.maxHeapSize = "1g"
        test.inputs.files(robolectricSdk)
        test.doFirst { test.systemProperty("robolectric.dependency.dir", robolectricSdk.singleFile.parentFile.absolutePath) }
    }
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:download"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.media3.ui)

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    robolectricSdk(libs.robolectric.androidAll)
}
