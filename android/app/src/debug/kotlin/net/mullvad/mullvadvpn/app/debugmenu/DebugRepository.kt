package net.mullvad.mullvadvpn.app.debugmenu

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ToggleableOption {
    VoucherAlwaysSucceeds,
}

typealias Options = HashMap<ToggleableOption, Boolean>

object DebugRepository {
    private val _optionsFlow: MutableStateFlow<Options> = MutableStateFlow(Options())
    val optionsFlow: StateFlow<Options> = _optionsFlow.asStateFlow()

    fun update(updater: (Options) -> Options) {
        _optionsFlow.update(updater)
    }

    val options: Options
        get() = _optionsFlow.value

    fun isOn(option: ToggleableOption) = options[option] == true
}
