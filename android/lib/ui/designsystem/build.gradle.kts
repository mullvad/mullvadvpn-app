plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.android.library.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.parcelize)
}

android {
    namespace = "net.mullvad.mullvadvpn.lib.ui.designsystem"

    buildFeatures { compose = true }
}

dependencies {
    implementation(projects.lib.model)
    implementation(projects.lib.ui.tag)
    implementation(projects.lib.ui.theme)
    implementation(projects.lib.ui.util)
    implementation(projects.lib.ui.icon)
    implementation(projects.lib.commonCompose)

    implementation(libs.compose.icons.extended)
}
