package net.mullvad.mullvadvpn.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope

class ApplicationScope private constructor(private val cs: CoroutineScope) : CoroutineScope by cs {
    companion object {
        fun createDoNotCallUseDiInstead(): ApplicationScope = ApplicationScope(MainScope())
    }
}
