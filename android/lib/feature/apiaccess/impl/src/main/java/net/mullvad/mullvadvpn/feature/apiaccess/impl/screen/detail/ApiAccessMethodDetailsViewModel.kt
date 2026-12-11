package net.mullvad.mullvadvpn.feature.apiaccess.impl.screen.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import arrow.core.Either
import arrow.core.raise.either
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.apiaccess.impl.screen.delete.DeleteApiAccessMethodConfirmationViewModel.Companion.ApiAccessMethodIdKey
import net.mullvad.mullvadvpn.lib.common.compose.MINIMUM_LOADING_TIME_MILLIS
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.util.delayAtLeast
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethodId
import net.mullvad.mullvadvpn.lib.model.TestApiAccessMethodError
import net.mullvad.mullvadvpn.lib.repository.ApiAccessRepository

@AssistedInject
class ApiAccessMethodDetailsViewModel(
    @Assisted private val apiAccessMethodId: ApiAccessMethodId,
    private val apiAccessRepository: ApiAccessRepository,
) : ViewModel() {
    private var testingJob: Job? = null

    private val _uiSideEffect = Channel<ApiAccessMethodDetailsSideEffect>(Channel.BUFFERED)
    val uiSideEffect = _uiSideEffect.receiveAsFlow()
    private val isTestingApiAccessMethodState = MutableStateFlow(false)
    val uiState =
        combine(
                apiAccessRepository.apiAccessMethodSettingById(apiAccessMethodId),
                apiAccessRepository.enabledApiAccessMethods(),
                apiAccessRepository.currentAccessMethod,
                isTestingApiAccessMethodState,
            ) {
                apiAccessMethodSetting,
                enabledApiAccessMethods,
                currentAccessMethod,
                isTestingApiAccessMethod ->
                ApiAccessMethodDetailsUiState.Content(
                    apiAccessMethodSetting = apiAccessMethodSetting,
                    isDisableable = enabledApiAccessMethods.any { it.id != apiAccessMethodId },
                    isCurrentMethod = currentAccessMethod?.id == apiAccessMethodId,
                    isTestingAccessMethod = isTestingApiAccessMethod,
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                ApiAccessMethodDetailsUiState.Loading(apiAccessMethodId = apiAccessMethodId),
            )

    fun setCurrentMethod() {
        testingJob = viewModelScope.launch {
            either {
                testMethodById().bind()
                apiAccessRepository
                    .setCurrentApiAccessMethod(apiAccessMethodId = apiAccessMethodId)
                    .bind()
            }
                .onLeft {
                    _uiSideEffect.send(
                        ApiAccessMethodDetailsSideEffect.UnableToSetCurrentMethod(
                            testMethodFailed = it is TestApiAccessMethodError,
                        ),
                    )
                }
        }
    }

    fun testMethod() {
        testingJob = viewModelScope.launch {
            val result = testMethodById()
            _uiSideEffect.send(
                ApiAccessMethodDetailsSideEffect.TestApiAccessMethodResult(result.isRight()),
            )
        }
    }

    fun setEnableMethod(enable: Boolean) {
        viewModelScope.launch {
            apiAccessRepository.setEnabledApiAccessMethod(apiAccessMethodId, enable).onLeft {
                _uiSideEffect.send(ApiAccessMethodDetailsSideEffect.GenericError)
            }
        }
    }

    fun openEditPage() {
        viewModelScope.launch {
            _uiSideEffect.send(ApiAccessMethodDetailsSideEffect.OpenEditPage(apiAccessMethodId))
        }
    }

    fun cancelTestMethod() {
        if (testingJob?.isActive == true) {
            testingJob?.cancel("User cancelled job")
            isTestingApiAccessMethodState.value = false
        }
    }

    private suspend fun testMethodById(): Either<TestApiAccessMethodError, Unit> {
        isTestingApiAccessMethodState.value = true
        return delayAtLeast(MINIMUM_LOADING_TIME_MILLIS) {
                apiAccessRepository.testApiAccessMethodById(apiAccessMethodId)
            }
            .onLeft { isTestingApiAccessMethodState.value = false }
            .onRight { isTestingApiAccessMethodState.value = false }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ApiAccessMethodDetailsViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ApiAccessMethodDetailsViewModel {
            return create(requireNotNull(extras[ApiAccessMethodIdKey]))
        }

        fun create(apiAccessMethodId: ApiAccessMethodId): ApiAccessMethodDetailsViewModel
    }

    companion object {
        val ApiAccessMethodIdKey = object : CreationExtras.Key<ApiAccessMethodId> {}
    }
}

sealed interface ApiAccessMethodDetailsSideEffect {
    data class OpenEditPage(val apiAccessMethodId: ApiAccessMethodId) :
        ApiAccessMethodDetailsSideEffect

    data object GenericError : ApiAccessMethodDetailsSideEffect

    data class TestApiAccessMethodResult(val successful: Boolean) : ApiAccessMethodDetailsSideEffect

    data class UnableToSetCurrentMethod(val testMethodFailed: Boolean) :
        ApiAccessMethodDetailsSideEffect
}
