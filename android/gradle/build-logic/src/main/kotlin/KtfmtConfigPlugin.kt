import com.ncorti.ktfmt.gradle.KtfmtExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure

class KtfmtConfigPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "com.ncorti.ktfmt.gradle")

            // Should be the same as the ktfmt config in build-logic/build.gradle.kts
            extensions.configure<KtfmtExtension> {
                kotlinLangStyle()
                maxWidth.set(100)
                removeUnusedImports.set(true)
            }
        }
    }
}
