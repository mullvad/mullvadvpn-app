import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask
import java.util.Properties
import utilities.PreBuildTask
import utilities.appVersionProvider
import utilities.isNonStableVersion

plugins {
    alias(libs.plugins.mullvad.utilities)
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.ktfmt) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.play.publisher) apply false
    alias(libs.plugins.kotlin.ksp) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.protobuf.core) apply false
    alias(libs.plugins.rust.android) apply false
    alias(libs.plugins.wire) apply false
    alias(libs.plugins.mullvad.metro) apply false

    alias(libs.plugins.detekt) apply true
    alias(libs.plugins.dependency.versions) apply true
    alias(libs.plugins.baselineprofile) apply false
}

buildscript {
    dependencies {
        //noinspection UseTomlInstead
        // Dependency class paths are required for Gradle metadata verification to work properly,
        // see:
        // https://github.com/gradle/gradle/issues/19228

        if (gradle.startParameter.writeDependencyVerifications.isNotEmpty()) {
            println("Writing dependency verification file, adding platform specific classpaths")
            val aapt = libs.android.gradle.aapt.get()
            val aaptVersion =
                "${libs.versions.android.gradle.plugin.get()}-${libs.versions.android.gradle.aapt.get()}"
            classpath("$aapt:$aaptVersion:linux")
            classpath("$aapt:$aaptVersion:osx")
            classpath("$aapt:$aaptVersion:windows")

            // Protoc plugin
            val protoc = libs.plugins.protobuf.protoc.get().toString()
            classpath("$protoc:linux-aarch_64@exe")
            classpath("$protoc:linux-ppcle_64@exe")
            classpath("$protoc:linux-s390_64@exe")
            classpath("$protoc:linux-x86_32@exe")
            classpath("$protoc:linux-x86_64@exe")
            classpath("$protoc:osx-aarch_64@exe")
            classpath("$protoc:windows-x86_32@exe")
            classpath("$protoc:windows-x86_64@exe")

            // Kotlin Native Prebuilt
            val prebuilt = libs.kotlin.native.prebuilt.get().toString()
            classpath("$prebuilt:windows-x86_64@zip")
            classpath("$prebuilt:linux-x86_64@tar.gz")
            classpath("$prebuilt:macos-aarch64@tar.gz")
        }
    }

    // These dependencies are added by the Wire plugin, but they are not needed for our build so we
    // exclude them.
    // Unfortunately, this is not possible to do using libs.version.toml
    // https://github.com/gradle/gradle/issues/26367#issuecomment-2120830998
    configurations.classpath {
        exclude(group = "it.krzeminski", module = "snakeyaml-engine-kmp-jvm")
        exclude(group = "it.krzeminski", module = "snakeyaml-engine-kmp")
        exclude(group = "io.outfoxx", module = "swiftpoet")
        exclude(group = "com.squareup.wire", module = "wire-swift-generator")
    }
}

tasks.withType<DependencyUpdatesTask> {
    gradleReleaseChannel = "current"
    rejectVersionIf { candidate.version.isNonStableVersion() }
}

// F-Droid's build server deletes this file, so only check it when it exists.
val daemonJvmVersion =
    providers
        .fileContents(layout.projectDirectory.file("gradle/gradle-daemon-jvm.properties"))
        .asText
        .orNull
        ?.let { Properties().apply { load(it.reader()) }.getProperty("toolchainVersion") }

val jvmToolchainVersion = libs.versions.jvm.toolchain.get()

check(daemonJvmVersion == null || daemonJvmVersion == jvmToolchainVersion) {
    """
    JVM version mismatch:
    jvm-toolchain = $jvmToolchainVersion (in gradle/libs.versions.toml)
    toolchainVersion = $daemonJvmVersion (in gradle/gradle-daemon-jvm.properties)
    """
        .trimIndent()
}

tasks.register("cleanAll") { dependsOn("clean", subprojects.map { "${it.path}:clean" }) }

// The preflight task is registered in the root project and settings.gradle.kts makes it
// run before any other build tasks. This is a known limitation:
// https://github.com/gradle/gradle/issues/29064
//
// The substringAfterLast split is used in order to catch both the plain
// and fully qualified task names ("fdroidRelease" and ":app:fdroidRelease").
val preflightSkipDirtyCheck =
    gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "fdroidRelease" }

tasks.register<PreBuildTask>("releasePreflight") {
    this.skipDirtyCheck.set(preflightSkipDirtyCheck)
    this.versionName.set(appVersionProvider.map { it.name.value })
}
