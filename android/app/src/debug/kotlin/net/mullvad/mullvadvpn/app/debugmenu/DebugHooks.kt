package net.mullvad.mullvadvpn.app.debugmenu

import androidx.lifecycle.viewModelScope
import java.lang.reflect.Field
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.jvm.java
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.redeemvoucher.impl.VoucherDialogState
import net.mullvad.mullvadvpn.feature.redeemvoucher.impl.VoucherDialogViewModel
import net.mullvad.mullvadvpn.lib.model.AccountData
import net.mullvad.mullvadvpn.lib.model.RedeemVoucherError
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.VoucherRepository

object DebugHooks : PreloadableScope() {

    @Volatile var overrideEnabled: Boolean = true

    val vmStateField by declaredField<VoucherDialogViewModel>("vmState")
    val voucherRepoField by declaredField<VoucherDialogViewModel>("voucherRepository")
    val accountRepoField by declaredField<VoucherRepository>("accountRepository")
    val accountStateField by declaredField<AccountRepository>("_mutableAccountData")

    @JvmStatic
    @Suppress("MagicNumber")
    fun onRedeem(vm: VoucherDialogViewModel, voucherInput: String) {
        val vmState: MutableStateFlow<VoucherDialogState> = vmStateField.cast(vm)

        vmState.update { VoucherDialogState.Verifying }
        vm.viewModelScope.launch {
            delay(500.milliseconds)
            if (voucherInput == "ABC") {
                val setError =
                    VoucherDialogViewModel::class
                        .java
                        .getDeclaredMethod("setError", RedeemVoucherError::class.java)
                        .apply { isAccessible = true }
                setError.invoke(vm, RedeemVoucherError.TooShortVoucher)
            } else {
                val voucherRepository: VoucherRepository = voucherRepoField.cast(vm)
                val accountRepo: AccountRepository = accountRepoField.cast(voucherRepository)
                val accountState: MutableStateFlow<AccountData?> =
                    accountStateField.cast(accountRepo)

                accountState.update {
                    it?.copy(expiryDate = ZonedDateTime.now().plusDays(30))
                }

                val handleAddedTime =
                    VoucherDialogViewModel::class
                        .java
                        .getDeclaredMethod("handleAddedTime", Long::class.java)
                        .apply { isAccessible = true }
                handleAddedTime.invoke(vm, ZonedDateTime.now().plusDays(2).toEpochSecond())
            }
        }
    }
}

inline fun <reified T> Field.cast(field: Any): T {
    return this.get(field) as T
}

open class PreloadableScope {
    private val lazyDelegates = CopyOnWriteArrayList<Lazy<*>>()

    fun <T> preloadedLazy(initializer: () -> T): Lazy<T> =
        lazy(initializer).also { lazyDelegates.add(it) }

    inline fun <reified T : Any> declaredField(fieldName: String): Lazy<Field> = preloadedLazy {
        T::class.java.getDeclaredField(fieldName).apply {
            isAccessible = true
        }
    }

    @Suppress("RETURN_VALUE_NOT_USED_COERCION")
    fun preload() {
        lazyDelegates.forEach { it.value }
    }
}
