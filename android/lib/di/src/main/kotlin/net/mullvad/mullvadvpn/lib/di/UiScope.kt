package net.mullvad.mullvadvpn.lib.di

// Scope for all things that is used by the ui, but is not required to keep the tunnel running
@Suppress("AbstractClassCanBeInterface") abstract class UiScope private constructor()
