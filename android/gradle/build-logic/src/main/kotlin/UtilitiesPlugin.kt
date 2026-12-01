import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply

class UtilitiesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        // Utilities are available via package import
        with(project) {
            apply(plugin = "mullvad.kotlin-toolchain")
            apply(plugin = "mullvad.ktfmt-config")
            apply(plugin = "io.github.ben-manes.versions.contributor")
        }
    }
}
