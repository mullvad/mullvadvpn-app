dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal() {
            content {
                includeGroup("org.cyclonedx")
                includeGroup("com.ncorti.ktfmt.gradle")
            }
        }
    }
    versionCatalogs { create("libs") { from(files("../libs.versions.toml")) } }
}

rootProject.name = "build-logic"
