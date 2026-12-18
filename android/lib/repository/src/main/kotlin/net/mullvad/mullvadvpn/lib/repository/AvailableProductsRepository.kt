package net.mullvad.mullvadvpn.lib.repository

import kotlinx.coroutines.flow.MutableStateFlow
import net.mullvad.mullvadvpn.lib.payment.model.PaymentProduct

/**
 * Keeps a state of all available Google Play products. This is required due to PaymentLogic is not
 * always available since it is scoped to activity.
 */
class AvailableProductsRepository {
    private val _allAvailableProducts = MutableStateFlow<List<PaymentProduct>?>(null)

    fun allAvailableProducts() = _allAvailableProducts.value

    fun update(products: List<PaymentProduct>) {
        _allAvailableProducts.value = products
    }
}
