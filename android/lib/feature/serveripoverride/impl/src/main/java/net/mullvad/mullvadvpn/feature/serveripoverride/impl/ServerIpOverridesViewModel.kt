package net.mullvad.mullvadvpn.feature.serveripoverride.impl

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import java.io.InputStreamReader
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.serveripoverride.api.ServerIpOverrideNavKey
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.toLc
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.SettingsPatchError
import net.mullvad.mullvadvpn.lib.repository.RelayOverridesRepository

@AssistedInject
class ServerIpOverridesViewModel(
    @Assisted navArgs: ServerIpOverrideNavKey,
    private val relayOverridesRepository: RelayOverridesRepository,
    private val contentResolver: ContentResolver,
) : ViewModel() {

    private val _uiSideEffect = Channel<ServerIpOverridesUiSideEffect>()
    val uiSideEffect = merge(_uiSideEffect.receiveAsFlow())

    val uiState: StateFlow<Lc<Boolean, ServerIpOverridesUiState>> =
        relayOverridesRepository.relayOverrides
            .filterNotNull()
            .map {
                ServerIpOverridesUiState(
                        overridesActive = it.isNotEmpty(),
                        isModal = navArgs.isModal,
                    )
                    .toLc<Boolean, ServerIpOverridesUiState>()
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(navArgs.isModal),
            )

    fun importFile(uri: Uri) = viewModelScope.launch {
        // Read json from file
        contentResolver.openInputStream(uri)?.use { inputStream ->
            val json = InputStreamReader(inputStream, Charsets.UTF_8).readText()
            applySettingsPatch(json)
        }
    }

    fun importText(json: String) = viewModelScope.launch { applySettingsPatch(json) }

    private fun applySettingsPatch(json: String) {
        // Since we are currently using waitForReady this will just wait to apply until gRPC is
        // ready
        viewModelScope.launch {
            relayOverridesRepository
                .applySettingsPatch(json)
                .fold(
                    { error ->
                        _uiSideEffect.send(ServerIpOverridesUiSideEffect.ImportResult(error))
                    },
                    { _uiSideEffect.send(ServerIpOverridesUiSideEffect.ImportResult(null)) },
                )
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ServerIpOverridesViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ServerIpOverridesViewModel {
            return create(requireNotNull(extras[ServerIpOverrideNavKey]))
        }

        fun create(
            navArgs: ServerIpOverrideNavKey,
        ): ServerIpOverridesViewModel
    }

    companion object {
        val ServerIpOverrideNavKey = object : CreationExtras.Key<ServerIpOverrideNavKey> {}
    }
}

sealed interface ServerIpOverridesUiSideEffect {
    data class ImportResult(val error: SettingsPatchError?) : ServerIpOverridesUiSideEffect
}

data class ServerIpOverridesUiState(val overridesActive: Boolean, val isModal: Boolean = false)
