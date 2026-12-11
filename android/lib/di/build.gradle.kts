plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.metro)
}

android { namespace = "net.mullvad.mullvadvpn.di" }

dependencies {
    implementation(libs.androidx.work.runtime.ktx)
}
