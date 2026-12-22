package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.VoucherCode

@Inject
@SingleIn(UiScope::class)
class VoucherRepository(
    private val managementService: ManagementService,
    private val accountRepository: AccountRepository,
) {
    suspend fun submitVoucher(voucher: VoucherCode) =
        managementService.submitVoucher(voucher).onRight {
            accountRepository.onVoucherRedeemed(it.newExpiryDate)
        }
}
