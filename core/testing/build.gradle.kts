plugins {
    alias(libs.plugins.utube.android.library)
}

android {
    namespace = "com.utube.core.testing"
}

// Test helpers shared by the unit tests of other modules: dispatcher rule, fixtures and fakes.
dependencies {
    api(project(":core:data"))
    api(project(":core:player"))
    api(project(":core:download"))
    api(libs.junit4)
    api(libs.kotlinx.coroutines.test)
    api(libs.turbine)
}
