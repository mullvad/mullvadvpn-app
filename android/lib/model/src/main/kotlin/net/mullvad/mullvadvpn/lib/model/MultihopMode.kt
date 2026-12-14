package net.mullvad.mullvadvpn.lib.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class MultihopMode : Parcelable {
    NEVER,
    ALWAYS,
    WHEN_NEEDED,
}
