import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.internal.Actions.with
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.assign
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import utilities.libs

class AndroidLibraryPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "com.android.library")
            apply(plugin = "mullvad.kotlin-toolchain")
            apply(plugin = "mullvad.detekt-config")
            apply(plugin = "mullvad.ktfmt-config")
            apply(plugin = "io.github.ben-manes.versions.contributor")

            extensions.configure<LibraryExtension> { buildFeatures { buildConfig = true } }
            extensions.configure<KotlinAndroidProjectExtension> {
                compilerOptions { allWarningsAsErrors = true }
            }

            dependencies {
                // This is so that as many dependencies as possible are aligned to versions in
                // the compose-bom, even if the module does not directly use compose.
                "implementation"(platform(libs.findLibrary("compose-bom").get()))
            }
        }
    }
}
