plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.android.library.compose)
    alias(libs.plugins.compose)
}

android {
    namespace = "net.mullvad.mullvadvpn.lib.tv"

    buildFeatures { compose = true }
}

dependencies {
    implementation(libs.kotlin.stdlib)
    implementation(libs.androidx.tv)
    implementation(libs.androidx.activity.compose)
    implementation(projects.lib.model)
    implementation(projects.lib.ui.resource)
    implementation(projects.lib.repository)
    implementation(projects.lib.ui.component)
    implementation(projects.lib.ui.theme)
}
