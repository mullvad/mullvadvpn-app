package net.mullvad.mullvadvpn.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.android.ActivityKey
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.di.MainGraph
import net.mullvad.mullvadvpn.di.UiGraph
import net.mullvad.mullvadvpn.di.UiGraphHolder
import net.mullvad.mullvadvpn.lib.common.constant.KEY_REQUEST_VPN_PROFILE
import net.mullvad.mullvadvpn.lib.common.util.CreateVpnProfile
import net.mullvad.mullvadvpn.lib.common.util.prepareVpnSafe
import net.mullvad.mullvadvpn.lib.endpoint.getApiEndpointConfigurationExtras
import net.mullvad.mullvadvpn.lib.grpc.GrpcConnectivityState
import net.mullvad.mullvadvpn.lib.model.PrepareError
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.serviceconnection.ServiceConnectionState

@ActivityKey
@ContributesIntoMap(AppScope::class, binding<Activity>())
@Inject
class MainActivity(
    private val uiGraphHolder: UiGraphHolder,
    private val mainGraphFactory: MainGraph.Factory,
) : ComponentActivity() {
    private val uiGraph: UiGraph
        get() = uiGraphHolder.uiGraph

    private val mainGraph: MainGraph by lazy { mainGraphFactory.create(this) }

    private val launchVpnPermission =
        registerForActivityResult(CreateVpnProfile()) { _ -> mullvadAppViewModel.connect() }

    private val apiEndpointFromIntentHolder
        get() = uiGraph.apiEndpointFromIntentHolder

    private val mullvadAppViewModel: MullvadAppViewModel by
        viewModels(
            factoryProducer = {
                viewModelFactory {
                    initializer<MullvadAppViewModel> { createMullvadAppViewModel() }
                }
            },
        )

    private val serviceConnectionManager
        get() = mainGraph.serviceConnectionManager

    private val splashCompleteRepository
        get() = uiGraph.splashCompleteRepository

    private val managementService
        get() = uiGraph.managementService

    private var isReadyNextDraw: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition {
            val isReady = isReadyNextDraw
            isReadyNextDraw = splashCompleteRepository.isSplashComplete()
            !isReady
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        super.onCreate(savedInstanceState)

        setContent {
            CompositionLocalProvider(
                LocalMetroViewModelFactory provides uiGraph.metroViewModelFactory,
            ) {
                AppTheme { MullvadApp() }
            }
        }

        // This is to protect against tapjacking attacks
        // This is applied at an OS level since Android 12 so it is only required on older versions
        // of Android
        // See https://developer.android.com/privacy-and-security/risks/tapjacking for more
        // information
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
            window.decorView.rootView.filterTouchesWhenObscured = true
        }

        // Needs to be before we start the service, since we need to access the intent there
        lifecycleScope.launch { intents().collect(::handleIntent) }

        // We use lifecycleScope here to get less start service in background exceptions
        // Se this article for more information:
        // https://medium.com/@lepicekmichal/android-background-service-without-hiccup-501e4479110f
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { serviceConnectionManager.bind() }
        }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        lifecycleScope.launch {
            // If service is to be started wait for it to be connected before dismissing Splash
            // screen
            managementService.connectionState
                .filterIsInstance<GrpcConnectivityState.Ready>()
                .first()
            splashCompleteRepository.onSplashCompleted()
        }
    }

    override fun onStop() {
        super.onStop()
        if (serviceConnectionManager.connectionState.value == ServiceConnectionState.Bound) {
            serviceConnectionManager.unbind()
        }
    }

    private fun handleIntent(intent: Intent) {
        when (val action = intent.action) {
            Intent.ACTION_MAIN ->
                apiEndpointFromIntentHolder.setApiEndpointOverride(
                    intent.getApiEndpointConfigurationExtras(),
                )

            KEY_REQUEST_VPN_PROFILE -> handleRequestVpnProfileIntent()
            else -> Logger.w("Unhandled intent action: $action")
        }
    }

    private fun handleRequestVpnProfileIntent() {
        prepareVpnSafe()
            .onLeft {
                when (it) {
                    is PrepareError.NotPrepared -> launchVpnPermission.launch(it.prepareIntent)
                    is PrepareError.OtherAlwaysOnApp,
                    is PrepareError.OtherLegacyAlwaysOnVpn -> mullvadAppViewModel.connect()
                }
            }
            .onRight {
                mullvadAppViewModel.connect()
            }
    }

    private fun ComponentActivity.intents() =
        callbackFlow<Intent> {
            send(intent)

            val listener = Consumer<Intent> { intent -> trySend(intent) }

            addOnNewIntentListener(listener)

            awaitClose { removeOnNewIntentListener(listener) }
        }

    private fun createMullvadAppViewModel(): MullvadAppViewModel =
        uiGraph.metroViewModelFactory
            .createManuallyAssistedFactory(MullvadAppViewModel.Factory::class)
            .invoke()
            .create(lifecycle)
}
