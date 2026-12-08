import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaBasePlugin
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import utilities.libs

private val COMPILER_ARGS = listOf("-Wextra")

class KotlinToolchainPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            plugins.withType<JavaBasePlugin> {
                extensions.configure<JavaPluginExtension> {
                    toolchain.languageVersion.set(
                        JavaLanguageVersion.of(
                            libs.findVersion("jvm-toolchain").get().requiredVersion,
                        ),
                    )
                }
            }

            tasks.withType<KotlinJvmCompile>().configureEach {
                compilerOptions.freeCompilerArgs.addAll(COMPILER_ARGS)
            }
        }
    }
}
