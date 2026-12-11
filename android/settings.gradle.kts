pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }

    // Common workaround since settings plugins can't use the version catalog.
    val versions = file("gradle/libs.versions.toml").readLines()
    fun version(name: String) =
        versions.first { it.startsWith("$name = ") }.substringAfter('"').substringBefore('"')

    plugins { id("com.android.settings") version version("android-gradle-plugin") }
}

plugins { id("com.android.settings") }

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// nix/android-gradle-settings-versions.nix reads the versions below, so keep each on one line.
android {
    // Updating the sdk version requires updating the version used in the build container.
    // See Bump SDK or container image template in Linear for more details.
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"
    // Updating the min sdk version also requires updating docker/Dockerfile,
    // ../ci/android/build-server/sign.sh and docs/BuildInstructions.md.
    minSdk = 28
    targetSdk = 37
    // Updating the ndk version also requires updating docker/Dockerfile, config/fdroid-test.yml and
    // docs/BuildInstructions.md. We also need to update the F-Droid fdroiddata repository once we
    // release next stable version.
    ndkVersion = "30.0.16248370"

    lint {
        lintConfig = settingsDir.resolve("config/lint.xml")
        abortOnError = true
        checkAllWarnings = true
        warningsAsErrors = true
    }
}

includeBuild("gradle/build-logic")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "MullvadVPN"

include(":app")

include(
    ":lib:billing",
    ":lib:common",
    ":lib:common-compose",
    ":lib:common-test",
    ":lib:di",
    ":lib:grpc",
    ":lib:endpoint",
    ":lib:feature:account:impl",
    ":lib:feature:account:api",
    ":lib:feature:addtime:impl",
    ":lib:feature:addtime:api",
    ":lib:feature:anticensorship:impl",
    ":lib:feature:anticensorship:api",
    ":lib:feature:apiaccess:impl",
    ":lib:feature:apiaccess:api",
    ":lib:feature:appicon:impl",
    ":lib:feature:appicon:api",
    ":lib:feature:appinfo:impl",
    ":lib:feature:appinfo:api",
    ":lib:feature:applisting:impl",
    ":lib:feature:applisting:api",
    ":lib:feature:appearance:impl",
    ":lib:feature:appearance:api",
    ":lib:feature:autoconnect:impl",
    ":lib:feature:autoconnect:api",
    ":lib:feature:customlist:impl",
    ":lib:feature:customlist:api",
    ":lib:feature:daita:impl",
    ":lib:feature:daita:api",
    ":lib:feature:deleteaccount:impl",
    ":lib:feature:deleteaccount:api",
    ":lib:feature:dns:impl",
    ":lib:feature:dns:api",
    ":lib:feature:filter:impl",
    ":lib:feature:filter:api",
    ":lib:feature:home:impl",
    ":lib:feature:home:api",
    ":lib:feature:language:impl",
    ":lib:feature:language:api",
    ":lib:feature:lansharing:api",
    ":lib:feature:lansharing:impl",
    ":lib:feature:location:impl",
    ":lib:feature:location:api",
    ":lib:feature:login:impl",
    ":lib:feature:login:api",
    ":lib:feature:managedevices:impl",
    ":lib:feature:managedevices:api",
    ":lib:feature:multihop:impl",
    ":lib:feature:multihop:api",
    ":lib:feature:multihopmigration:impl",
    ":lib:feature:multihopmigration:api",
    ":lib:feature:notification:impl",
    ":lib:feature:notification:api",
    ":lib:feature:customvpn:api",
    ":lib:feature:customvpn:impl",
    ":lib:feature:onboarding:impl",
    ":lib:feature:onboarding:api",
    ":lib:feature:problemreport:impl",
    ":lib:feature:problemreport:api",
    ":lib:feature:redeemvoucher:impl",
    ":lib:feature:redeemvoucher:api",
    ":lib:feature:serveripoverride:impl",
    ":lib:feature:serveripoverride:api",
    ":lib:feature:settings:impl",
    ":lib:feature:settings:api",
    ":lib:feature:splittunneling:impl",
    ":lib:feature:splittunneling:api",
    ":lib:feature:vpnsettings:impl",
    ":lib:feature:vpnsettings:api",
    ":lib:map",
    ":lib:model",
    ":lib:navigation",
    ":lib:payment",
    ":lib:push-notification",
    ":lib:repository",
    ":lib:screen-test",
    ":lib:talpid",
    ":lib:tv",
    ":lib:ui:designsystem",
    ":lib:ui:component",
    ":lib:ui:icon",
    ":lib:ui:resource",
    ":lib:ui:tag",
    ":lib:ui:theme",
    ":lib:ui:util",
    ":lib:usecase",
    ":lib:user-preferences",
)

include(
    ":test",
    ":test:arch",
    ":test:benchmark",
    ":test:common",
    ":test:api",
    ":test:e2e",
    ":test:mockapi",
    ":test:detekt",
    ":test:baselineprofile",
)

gradle.lifecycle.beforeProject {
    // Set group based on the full module path.
    group = "net.mullvad.mullvadvpn" + path.substringBeforeLast(':').replace(':', '.')
    // Set fixed module version the same way we do for workspace crates.
    version = "0.0.0"

    // `base` adds the `clean` task, which projects without a build file would otherwise lack.
    pluginManager.apply("base")

    // Ensure clean tasks run first.
    tasks.configureEach {
        if (!name.contains("clean", ignoreCase = true)) mustRunAfter("clean", ":cleanAll")
    }

    // Ensure the release preflight checks run first in release builds.
    if (gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) }) {
        tasks.configureEach {
            if (name != "releasePreflight" && !name.contains("clean", ignoreCase = true))
                dependsOn(":releasePreflight")
        }
    }
}
