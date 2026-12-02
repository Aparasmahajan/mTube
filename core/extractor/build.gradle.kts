plugins {
    alias(libs.plugins.utube.android.library)
}

android {
    namespace = "com.utube.core.extractor"
}

dependencies {
    implementation(project(":core:network"))
}
