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

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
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
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.network.okhttp)
}
