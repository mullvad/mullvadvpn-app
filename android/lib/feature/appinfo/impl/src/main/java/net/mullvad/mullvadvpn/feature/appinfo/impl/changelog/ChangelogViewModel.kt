package net.mullvad.mullvadvpn.feature.appinfo.impl.changelog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.appinfo.api.ChangelogNavKey
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.BuildVersion
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository

@AssistedInject
class ChangelogViewModel(
    @Assisted navArgs: ChangelogNavKey,
    private val changelogRepository: ChangelogRepository,
    buildVersion: BuildVersion,
) : ViewModel() {

    val uiState: StateFlow<ChangelogUiState> =
        MutableStateFlow(
            ChangelogUiState(
                navArgs.isModal,
                buildVersion.name,
                changelogRepository.getLastVersionChanges(),
            ),
        )

    fun dismissChangelogNotification() = viewModelScope.launch {
        changelogRepository.setDismissNewChangelogNotification()
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ChangelogViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ChangelogViewModel {
            return create(requireNotNull(extras[ChangelogNavKey]))
        }

        fun create(navArgs: ChangelogNavKey): ChangelogViewModel
    }

    companion object {
        val ChangelogNavKey = object : CreationExtras.Key<ChangelogNavKey> {}
    }
}
