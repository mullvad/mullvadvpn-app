plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.android.library.compose)
}

android {
    namespace = "net.mullvad.mullvadvpn.lib.ui.theme"
}

dependencies {
    implementation(libs.kotlin.stdlib)
}
