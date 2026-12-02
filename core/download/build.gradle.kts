plugins {
    alias(libs.plugins.utube.android.library)
}

android {
    namespace = "com.utube.core.download"
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:extractor"))
}
