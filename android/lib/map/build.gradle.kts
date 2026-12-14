plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.unit.test)
    alias(libs.plugins.mullvad.android.library.compose)
}

android {
    namespace = "net.mullvad.mullvadvpn.lib.map"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(projects.lib.model)
    implementation(projects.lib.ui.theme)

    implementation(libs.androidx.lifecycle.runtime)

    implementation(libs.kermit)
}
