plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.android.library.compose)
}

android {
    namespace = "net.mullvad.mullvadvpn.lib.ui.util"
}

dependencies {
    implementation(libs.compose.icons.extended)

    implementation(projects.lib.ui.theme)
}
