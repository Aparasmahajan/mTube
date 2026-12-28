import com.android.build.api.dsl.ApplicationExtension
import com.utube.buildlogic.configureKotlinAndroid
import com.utube.buildlogic.libs
import com.utube.buildlogic.versionInt
import java.io.File
import java.util.Properties
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            pluginManager.apply("org.jetbrains.kotlin.android")

            extensions.configure<ApplicationExtension> {
                configureKotlinAndroid(this)
                defaultConfig.targetSdk = libs.versionInt("targetSdk")

                val signing = releaseSigning()
                if (signing != null) {
                    signingConfigs.create("release") {
                        storeFile = signing.first.parentFile.resolve(signing.second.getProperty("storeFile"))
                        storePassword = signing.second.getProperty("storePassword")
                        keyAlias = signing.second.getProperty("keyAlias")
                        keyPassword = signing.second.getProperty("keyPassword")
                    }
                }

                buildTypes {
                    debug {
                        applicationIdSuffix = ".debug"
                    }
                    release {
                        // Without the key, release builds still work but come out unsigned.
                        signingConfig = signingConfigs.findByName("release")
                        isMinifyEnabled = true
                        isShrinkResources = true
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro",
                        )
                    }
                }

                packaging {
                    resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
                }
            }
        }
    }

    /**
     * The release key, described by `utube-release.properties` in the user's Android folder
     * (`~/.android`), never in the project: storeFile (beside it), storePassword, keyAlias, keyPassword.
     */
    private fun releaseSigning(): Pair<File, Properties>? {
        val folder = System.getenv("ANDROID_USER_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".android")
        val file = folder.resolve("utube-release.properties").takeIf(File::isFile) ?: return null
        return file to Properties().apply { file.inputStream().use(::load) }
    }
}
