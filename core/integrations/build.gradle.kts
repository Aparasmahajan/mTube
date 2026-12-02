plugins {
    alias(libs.plugins.utube.android.library)
}

android {
    namespace = "com.utube.core.integrations"
}

dependencies {
    implementation(project(":core:network"))
}
