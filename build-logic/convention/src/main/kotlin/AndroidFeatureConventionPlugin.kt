import com.utube.buildlogic.lib
import com.utube.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * A `feature:*` module: a Compose library with Hilt and type-safe navigation.
 * Features may depend on `core:*` modules only, never on other features.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("utube.android.library")
            pluginManager.apply("utube.android.compose")
            pluginManager.apply("utube.hilt")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")

            dependencies {
                add("implementation", project(":core:ui"))
                add("implementation", project(":core:data"))

                add("implementation", libs.lib("androidx-hilt-navigation-compose"))
                add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
                add("implementation", libs.lib("androidx-lifecycle-viewmodel-compose"))
                add("implementation", libs.lib("androidx-navigation-compose"))
                add("implementation", libs.lib("kotlinx-serialization-json"))

                add("testImplementation", project(":core:testing"))
            }

            // Enforce the dependency rule from docs/ARCHITECTURE.md.
            afterEvaluate {
                configurations.forEach { configuration ->
                    configuration.dependencies
                        .filterIsInstance<org.gradle.api.artifacts.ProjectDependency>()
                        .filter { it.path.startsWith(":feature:") && it.path != path }
                        .forEach { dependency ->
                            throw org.gradle.api.GradleException(
                                "$path depends on ${dependency.path}. Features must not depend on each other.",
                            )
                        }
                }
            }
        }
    }
}
