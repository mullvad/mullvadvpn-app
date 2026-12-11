plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.metro)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.mullvad.unit.test)
}

android { namespace = "net.mullvad.mullvadvpn.feature.pushnotifications" }

dependencies {
    implementation(projects.lib.common)
    implementation(projects.lib.di)
    implementation(projects.lib.model)
    implementation(projects.lib.repository)
    implementation(projects.lib.userPreferences)
    implementation(projects.lib.ui.resource)

    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.arrow)
    implementation(libs.kermit)
    implementation(libs.metro.android)
    implementation(libs.protobuf.kotlin.lite)
}
