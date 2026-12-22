import dev.zacsweers.metro.gradle.MetroPluginExtension
import dev.zacsweers.metro.gradle.OptionalBindingBehavior
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class MullvadMetroPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("dev.zacsweers.metro")
            extensions.configure<MetroPluginExtension> {
                optionalBindingBehavior.set(OptionalBindingBehavior.REQUIRE_OPTIONAL_BINDING)
            }
        }
    }
}
