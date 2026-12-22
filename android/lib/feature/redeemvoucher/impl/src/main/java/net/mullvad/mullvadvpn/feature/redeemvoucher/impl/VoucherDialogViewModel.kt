package net.mullvad.mullvadvpn.feature.redeemvoucher.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.raise.either
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ParseVoucherCodeError
import net.mullvad.mullvadvpn.lib.model.RedeemVoucherError
import net.mullvad.mullvadvpn.lib.model.VoucherCode
import net.mullvad.mullvadvpn.lib.repository.VoucherRepository
import net.mullvad.mullvadvpn.lib.usecase.InternetAvailableUseCase

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class VoucherDialogViewModel(
    private val voucherRepository: VoucherRepository,
    private val internetAvailableUseCase: InternetAvailableUseCase,
) : ViewModel() {

    private val vmState = MutableStateFlow<VoucherDialogState>(VoucherDialogState.Default)
    private val voucherInput = MutableStateFlow("")

    val uiState =
        combine(vmState, voucherInput) { state, input ->
                VoucherDialogUiState(voucherInput = input, voucherState = state)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                VoucherDialogUiState.INITIAL,
            )

    fun onRedeem(voucherInput: String) {
        vmState.update { VoucherDialogState.Verifying }
        viewModelScope.launch {
            either {
                    val voucherCode =
                        VoucherCode.fromString(voucherInput)
                            .mapLeft {
                                when (it) {
                                    is ParseVoucherCodeError.AllDigit ->
                                        RedeemVoucherError.EnteredAccountNumber
                                    is ParseVoucherCodeError.TooShort ->
                                        RedeemVoucherError.TooShortVoucher
                                }
                            }
                            .bind()
                    voucherRepository.submitVoucher(voucherCode).bind()
                }
                .fold(
                    { error -> setError(error) },
                    { success -> handleAddedTime(success.timeAdded) },
                )
        }
    }

    fun onVoucherInputChange(voucherString: String) {
        // Remove any errors when the user starts typing again
        vmState.update { VoucherDialogState.Default }
        if (VoucherRegexHelper.validate(voucherString)) {
            val trimmedVoucher = VoucherRegexHelper.trim(voucherString)
            voucherInput.value =
                trimmedVoucher.take(Integer.min(VOUCHER_LENGTH, trimmedVoucher.length)).uppercase()
        }
    }

    private fun handleAddedTime(timeAdded: Long) {
        viewModelScope.launch { vmState.update { VoucherDialogState.Success(timeAdded) } }
    }

    private fun setError(error: RedeemVoucherError) {
        viewModelScope.launch {
            vmState.update {
                if (error is RedeemVoucherError.ApiUnreachable && !internetAvailableUseCase()) {
                    VoucherDialogState.Error.NoInternet
                } else {
                    VoucherDialogState.Error.DaemonError(error)
                }
            }
        }
    }
}
