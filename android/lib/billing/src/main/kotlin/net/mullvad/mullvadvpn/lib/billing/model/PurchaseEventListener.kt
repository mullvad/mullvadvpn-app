package net.mullvad.mullvadvpn.lib.billing.model

fun interface PurchaseEventListener {
    fun purchaseUpdated(event: PurchaseEvent)
}
