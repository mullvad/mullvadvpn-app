import de.mannodermaus.gradle.plugins.junit5.dsl.AndroidJUnitPlatformExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import utilities.libs

class UnitTestPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "mullvad.kotlin-toolchain")
            apply(plugin = "mullvad.detekt-config")
            apply(plugin = "mullvad.ktfmt-config")
            apply(plugin = "io.github.ben-manes.versions.contributor")
            apply(plugin = "de.mannodermaus.android-junit5")

            if (!project.layout.projectDirectory.dir("src/androidTest").asFile.exists()) {
                                extensions.configure<AndroidJUnitPlatformExtension> {
                                        instrumentationTests { enabled.set(false) }
                                    }
                            }

            dependencies {
                "testImplementation"(project(":lib:common-test"))
                "testImplementation"(libs.findLibrary("kotlinx.coroutines.test").get())
                "testImplementation"(libs.findLibrary("mockk").get())
                "testImplementation"(libs.findLibrary("junit-jupiter-api").get())
                "testImplementation"(libs.findLibrary("junit.jupiter.params").get())
                "testRuntimeOnly"(libs.findLibrary("junit-jupiter-engine").get())
                "testImplementation"(libs.findLibrary("turbine").get())
                "testImplementation"(libs.findLibrary("kotlin.test").get())
                "testImplementation"(libs.findLibrary("junit5.android.test.core").get())
                "testImplementation"(libs.findLibrary("junit5.android.test.extensions").get())
            }

            tasks.register("testAllUnitTests") {
                val testTask =
                    target.tasks.findByName("testDebugUnitTest")
                        // Modules with flavors will not have normal test tasks so we test with
                        // ossProdDebug
                        ?: target.tasks.getByName("testOssProdDebugUnitTest")
                // This is to make sure that all unit tests are always executed
                testTask.outputs.upToDateWhen { false }
                dependsOn(testTask)
            }
        }
    }
}
