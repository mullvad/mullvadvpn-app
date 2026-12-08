import com.android.build.gradle.api.AndroidBasePlugin
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePluginWrapper
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper
import utilities.libs

private val COMPILER_ARGS = listOf("-Wextra")

class KotlinToolchainPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            plugins.withType<JavaBasePlugin> {
                extensions.configure<JavaPluginExtension> {
                    toolchain.languageVersion.set(
                        JavaLanguageVersion.of(libs.findVersion("jvm-toolchain").get().requiredVersion)
                    )
                }
            }

            tasks.withType<KotlinJvmCompile>().configureEach {
                compilerOptions.freeCompilerArgs.addAll(COMPILER_ARGS)
            }
        }
    }
}
