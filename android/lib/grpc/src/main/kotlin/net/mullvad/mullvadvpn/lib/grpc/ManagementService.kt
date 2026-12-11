// Detekt reports false positives here because it doesn't do type resolution on the gRPC
// generated code.
@file:Suppress("RedundantSuspendModifier")

package net.mullvad.mullvadvpn.lib.grpc

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import arrow.optics.Lens
import arrow.optics.copy
import arrow.optics.dsl.index
import arrow.optics.typeclasses.Index
import co.touchlab.kermit.Logger
import com.squareup.wire.GrpcClient
import com.squareup.wire.GrpcException
import com.squareup.wire.GrpcStatus
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mullvad_daemon.management_interface.CustomVpnConfigError
import mullvad_daemon.management_interface.CustomVpnRawImport
import mullvad_daemon.management_interface.DaemonEvent
import mullvad_daemon.management_interface.Device
import mullvad_daemon.management_interface.DeviceRemoval
import mullvad_daemon.management_interface.ManagementServiceClient
import mullvad_daemon.management_interface.NewCustomList
import mullvad_daemon.relay_selector.RelaySelectorServiceClient
import net.mullvad.mullvadvpn.lib.grpc.mapper.fromDomain
import net.mullvad.mullvadvpn.lib.grpc.mapper.toDomain
import net.mullvad.mullvadvpn.lib.grpc.util.GrpcEventListener
import net.mullvad.mullvadvpn.lib.grpc.util.UnixDomainSocketFactory
import net.mullvad.mullvadvpn.lib.grpc.util.executeWithRetry
import net.mullvad.mullvadvpn.lib.model.AccountData
import net.mullvad.mullvadvpn.lib.model.AccountNumber
import net.mullvad.mullvadvpn.lib.model.AddApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.AddSplitTunnelingAppError
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethod
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethodId
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethodSetting
import net.mullvad.mullvadvpn.lib.model.AppVersionInfo as ModelAppVersionInfo
import net.mullvad.mullvadvpn.lib.model.Cipher
import net.mullvad.mullvadvpn.lib.model.ClearAccountHistoryError
import net.mullvad.mullvadvpn.lib.model.ClearAllOverridesError
import net.mullvad.mullvadvpn.lib.model.ClearMigrationMessageError
import net.mullvad.mullvadvpn.lib.model.ConnectError
import net.mullvad.mullvadvpn.lib.model.Constraint
import net.mullvad.mullvadvpn.lib.model.CreateAccountError
import net.mullvad.mullvadvpn.lib.model.CreateCustomListError
import net.mullvad.mullvadvpn.lib.model.CustomList as ModelCustomList
import net.mullvad.mullvadvpn.lib.model.CustomListAlreadyExists
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.model.CustomListName
import net.mullvad.mullvadvpn.lib.model.CustomVpnConfig as ModelCustomVpnConfig
import net.mullvad.mullvadvpn.lib.model.DefaultDnsOptions
import net.mullvad.mullvadvpn.lib.model.DeleteAccountError
import net.mullvad.mullvadvpn.lib.model.DeleteCustomListError
import net.mullvad.mullvadvpn.lib.model.DeleteDeviceError
import net.mullvad.mullvadvpn.lib.model.Device as ModelDevice
import net.mullvad.mullvadvpn.lib.model.DeviceId
import net.mullvad.mullvadvpn.lib.model.DeviceState as ModelDeviceState
import net.mullvad.mullvadvpn.lib.model.DeviceUpdateError
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.DnsOptions as ModelDnsOptions
import net.mullvad.mullvadvpn.lib.model.DnsOptions
import net.mullvad.mullvadvpn.lib.model.DnsState as ModelDnsState
import net.mullvad.mullvadvpn.lib.model.DnsState
import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.GetAccountDataError
import net.mullvad.mullvadvpn.lib.model.GetAccountHistoryError
import net.mullvad.mullvadvpn.lib.model.GetCustomVpnConfigError
import net.mullvad.mullvadvpn.lib.model.GetDeviceListError
import net.mullvad.mullvadvpn.lib.model.GetMigrationEventError
import net.mullvad.mullvadvpn.lib.model.GetShadowsocksCiphersError
import net.mullvad.mullvadvpn.lib.model.GetVersionInfoError
import net.mullvad.mullvadvpn.lib.model.IpVersion
import net.mullvad.mullvadvpn.lib.model.LoginAccountError
import net.mullvad.mullvadvpn.lib.model.LogoutAccountError
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.NameAlreadyExists
import net.mullvad.mullvadvpn.lib.model.NewAccessMethodSetting
import net.mullvad.mullvadvpn.lib.model.ObfuscationMode
import net.mullvad.mullvadvpn.lib.model.ObfuscationSettings
import net.mullvad.mullvadvpn.lib.model.Ownership as ModelOwnership
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.model.PlayExternalObfuscatedAccountId
import net.mullvad.mullvadvpn.lib.model.PlayPurchase
import net.mullvad.mullvadvpn.lib.model.PlayPurchaseInitError
import net.mullvad.mullvadvpn.lib.model.PlayPurchaseVerifyError
import net.mullvad.mullvadvpn.lib.model.Port
import net.mullvad.mullvadvpn.lib.model.Providers as ModelProviders
import net.mullvad.mullvadvpn.lib.model.QuantumResistantState as ModelQuantumResistantState
import net.mullvad.mullvadvpn.lib.model.RedeemVoucherError
import net.mullvad.mullvadvpn.lib.model.RedeemVoucherSuccess
import net.mullvad.mullvadvpn.lib.model.RelayConstraints
import net.mullvad.mullvadvpn.lib.model.RelayHopType
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.RelayItemId as ModelRelayItemId
import net.mullvad.mullvadvpn.lib.model.RelayItemId
import net.mullvad.mullvadvpn.lib.model.RelayList as ModelRelayList
import net.mullvad.mullvadvpn.lib.model.RelayList
import net.mullvad.mullvadvpn.lib.model.RelayPartitions
import net.mullvad.mullvadvpn.lib.model.RelaySelectorPredicate
import net.mullvad.mullvadvpn.lib.model.RelaySettings
import net.mullvad.mullvadvpn.lib.model.RemoveApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.RemoveSplitTunnelingAppError
import net.mullvad.mullvadvpn.lib.model.SetAllowLanError
import net.mullvad.mullvadvpn.lib.model.SetApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.SetCustomVpnConfigError
import net.mullvad.mullvadvpn.lib.model.SetDaitaSettingsError
import net.mullvad.mullvadvpn.lib.model.SetDnsOptionsError
import net.mullvad.mullvadvpn.lib.model.SetObfuscationOptionsError
import net.mullvad.mullvadvpn.lib.model.SetRelayLocationError
import net.mullvad.mullvadvpn.lib.model.SetWireguardConstraintsError
import net.mullvad.mullvadvpn.lib.model.SetWireguardMtuError
import net.mullvad.mullvadvpn.lib.model.SetWireguardQuantumResistantError
import net.mullvad.mullvadvpn.lib.model.Settings as ModelSettings
import net.mullvad.mullvadvpn.lib.model.SettingsPatchError
import net.mullvad.mullvadvpn.lib.model.SplitFilterMigration
import net.mullvad.mullvadvpn.lib.model.TestApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.TunnelState as ModelTunnelState
import net.mullvad.mullvadvpn.lib.model.TunnelStats as ModelTunnelStats
import net.mullvad.mullvadvpn.lib.model.UnknownApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.UnknownCustomListError
import net.mullvad.mullvadvpn.lib.model.UpdateApiAccessMethodError
import net.mullvad.mullvadvpn.lib.model.UpdateCustomListError
import net.mullvad.mullvadvpn.lib.model.UpdateRelayLocationsError
import net.mullvad.mullvadvpn.lib.model.VoucherCode
import net.mullvad.mullvadvpn.lib.model.WebsiteAuthToken
import net.mullvad.mullvadvpn.lib.model.WireguardConstraints
import net.mullvad.mullvadvpn.lib.model.WireguardEndpointData as ModelWireguardEndpointData
import net.mullvad.mullvadvpn.lib.model.addresses
import net.mullvad.mullvadvpn.lib.model.customOptions
import net.mullvad.mullvadvpn.lib.model.defaultOptions
import net.mullvad.mullvadvpn.lib.model.entryLocation
import net.mullvad.mullvadvpn.lib.model.entryOwnership
import net.mullvad.mullvadvpn.lib.model.entryProviders
import net.mullvad.mullvadvpn.lib.model.ipVersion
import net.mullvad.mullvadvpn.lib.model.location
import net.mullvad.mullvadvpn.lib.model.lwo
import net.mullvad.mullvadvpn.lib.model.multihop
import net.mullvad.mullvadvpn.lib.model.ownership
import net.mullvad.mullvadvpn.lib.model.providers
import net.mullvad.mullvadvpn.lib.model.relayConstraints
import net.mullvad.mullvadvpn.lib.model.selectedObfuscationMode
import net.mullvad.mullvadvpn.lib.model.shadowsocks
import net.mullvad.mullvadvpn.lib.model.state
import net.mullvad.mullvadvpn.lib.model.udp2tcp
import net.mullvad.mullvadvpn.lib.model.wireguardConstraints
import net.mullvad.mullvadvpn.lib.model.wireguardPort
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import wire_wrappers.WireBoolValue
import wire_wrappers.WireStringValue
import wire_wrappers.WireUInt32Value

@Suppress("TooManyFunctions", "LargeClass")
class ManagementService(
    rpcSocketFile: File,
    private val extensiveLogging: Boolean,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private var job: Job? = null

    private val connectionListener = GrpcEventListener()

    // We expect daemon to create the rpc socket file on the path provided on initialization
    private val client = socketClient(rpcSocketFile)

    val connectionState: StateFlow<GrpcConnectivityState> =
        connectionListener.connectionState
            .onEach { Logger.i("ManagementService connection state: $it") }
            .stateIn(scope, SharingStarted.Eagerly, GrpcConnectivityState.Closed)

    private val service: RelaySelectorServiceClient by lazy {
        GrpcClient.Builder()
            .client(client)
            // GrpcClient.Build requires a base url, but the actual url is not used since we use a
            // UDS instead.
            .baseUrl(BASE_URL)
            .minMessageToCompress(Long.MAX_VALUE)
            .build()
            .create(RelaySelectorServiceClient::class)
    }

    suspend fun partitionRelays(
        predicate: RelaySelectorPredicate,
    ): Either<PartitionRelaysError, RelayPartitions> =
        Either.catch {
                service.PartitionRelays().executeWithRetry(predicate.fromDomain()).toDomain().also {
                    Logger.d("Partition relays matches: ${it.matches}")
                }
            }
            .mapLeft(PartitionRelaysError::Unknown)

    private val grpc: ManagementServiceClient by lazy {
        GrpcClient.Builder()
            .client(client)
            // GrpcClient.Build requires a base url, but the actual url is not used since we use a
            // UDS instead.
            .baseUrl(BASE_URL)
            .minMessageToCompress(Long.MAX_VALUE)
            .build()
            .create(ManagementServiceClient::class)
    }

    private val _mutableDeviceState = MutableStateFlow<ModelDeviceState?>(null)
    val deviceState: Flow<ModelDeviceState> = _mutableDeviceState.filterNotNull()

    private val _mutableTunnelState = MutableStateFlow<ModelTunnelState?>(null)
    val tunnelState: Flow<ModelTunnelState> = _mutableTunnelState.filterNotNull()

    private val _mutableSettings = MutableStateFlow<ModelSettings?>(null)
    val settings: Flow<ModelSettings> = _mutableSettings.filterNotNull()

    private val _mutableVersionInfo = MutableStateFlow<ModelAppVersionInfo?>(null)
    val versionInfo: Flow<ModelAppVersionInfo> = _mutableVersionInfo.filterNotNull()

    private val _mutableRelayList = MutableStateFlow<RelayList?>(null)
    val relayList: Flow<RelayList> = _mutableRelayList.filterNotNull()

    val relayCountries: Flow<List<RelayItem.Location.Country>> = relayList.map { it.countries }

    private val _mutableTunnelStats = MutableStateFlow<ModelTunnelStats?>(null)
    /** Traffic stats of the custom VPN, while it is in use. */
    val tunnelStats: Flow<ModelTunnelStats> = _mutableTunnelStats.filterNotNull()

    val wireguardEndpointData: Flow<ModelWireguardEndpointData> = relayList.map {
        it.wireguardEndpointData
    }

    private val _mutableCurrentAccessMethod = MutableStateFlow<ApiAccessMethodSetting?>(null)
    val currentAccessMethod: Flow<ApiAccessMethodSetting> =
        _mutableCurrentAccessMethod.filterNotNull()

    fun start() {
        // Just to ensure that connection is set up since the connection won't be setup without a
        // call to the daemon
        if (job != null) {
            error("ManagementService already started")
        }

        job = scope.launch { subscribeEvents() }
    }

    fun stop() {
        job?.cancel(message = "ManagementService stopped")
            ?: error("ManagementService already stopped")
        job = null
        connectionListener.setClosedConnectionState()
    }

    private suspend fun subscribeEvents() =
        withContext(ioDispatcher) {
            while (isActive) {
                try {
                    // Coroutine scope is used to make sure that both the event listener and the
                    // initial state fetch are done before it will loop again.
                    // Since the event listener is listening until the coroutine is canceled, this
                    // will only happen if an exception is thrown.
                    coroutineScope {
                        launch {
                            val channel = grpc.EventsListen().executeIn(this, Unit)
                            channel.receiveAsFlow().collect(::handleEvent)
                        }

                        getInitialServiceState()
                    }
                } catch (e: IOException) {
                    Logger.e("Failed to fetch subscribe to events", e)
                    delay(SUBSCRIBE_EVENTS_ERROR_DELAY)
                }
            }
        }

    private fun handleEvent(daemonEvent: DaemonEvent) {
        if (extensiveLogging) {
            Logger.v("Event: $daemonEvent")
        }

        when (val event = daemonEvent.event) {
            is DaemonEvent.Event.Device ->
                event.value.new_state?.let { deviceState ->
                    _mutableDeviceState.update { deviceState.toDomain() }
                }
            is DaemonEvent.Event.NewAccessMethod ->
                _mutableCurrentAccessMethod.update { event.value.toDomain() }
            is DaemonEvent.Event.RelayList -> _mutableRelayList.update { event.value.toDomain() }
            is DaemonEvent.Event.Settings -> _mutableSettings.update { event.value.toDomain() }
            is DaemonEvent.Event.TunnelState ->
                _mutableTunnelState.update { event.value.toDomain() }
            is DaemonEvent.Event.VersionInfo ->
                _mutableVersionInfo.update { event.value.toDomain() }
            is DaemonEvent.Event.RemoveDevice,
            is DaemonEvent.Event.LeakInfo,
            is DaemonEvent.Event.CustomVpnSettings,
            null -> {}
        }
    }

    suspend fun updateDevice(): Either<DeviceUpdateError, Unit> =
        Either.catch { grpc.UpdateDevice().executeWithRetry(Unit) }
            .onLeft { Logger.e("Update device error") }
            .mapLeft { DeviceUpdateError(it) }

    suspend fun getDeviceList(token: AccountNumber): Either<GetDeviceListError, List<ModelDevice>> =
        Either.catch { grpc.ListDevices().executeWithRetry(token.value.toStringValue()) }
            .map { it.devices.map(Device::toDomain) }
            .onLeft { Logger.e("Get device list error") }
            .mapLeft { GetDeviceListError.Unknown(it) }

    suspend fun removeDevice(
        token: AccountNumber,
        deviceId: DeviceId,
    ): Either<DeleteDeviceError, Unit> =
        Either.catch {
                grpc
                    .RemoveDevice()
                    .executeWithRetry(
                        DeviceRemoval(
                            account_number = token.value,
                            device_id = deviceId.value.toString(),
                        ),
                    )
            }
            .onLeft { Logger.e("Remove device error") }
            .mapLeft { DeleteDeviceError.Unknown(it) }

    suspend fun connect(): Either<ConnectError, Boolean> =
        Either.catch { grpc.ConnectTunnel().executeWithRetry(Unit).value }
            .onLeft { Logger.e("Connect error") }
            .mapLeft(ConnectError::Unknown)

    suspend fun disconnect(disconnectReason: DisconnectReason): Either<ConnectError, Boolean> =
        Either.catch {
                grpc
                    .DisconnectTunnel()
                    .executeWithRetry(disconnectReason.logString.toStringValue())
                    .value
            }
            .onLeft { Logger.e("Disconnect error") }
            .mapLeft(ConnectError::Unknown)

    suspend fun reconnect(): Either<ConnectError, Boolean> =
        Either.catch { grpc.ReconnectTunnel().executeWithRetry(Unit).value }
            .onLeft { Logger.e("Reconnect error") }
            .mapLeft(ConnectError::Unknown)

    private suspend fun getTunnelState(): ModelTunnelState =
        grpc.GetTunnelState().executeWithRetry(Unit).toDomain()

    private suspend fun getSettings(): ModelSettings =
        grpc.GetSettings().executeWithRetry(Unit).toDomain()

    private suspend fun getDeviceState(): ModelDeviceState =
        grpc.GetDevice().executeWithRetry(Unit).toDomain()

    private suspend fun getRelayList(): ModelRelayList =
        grpc.GetRelayLocations().executeWithRetry(Unit).toDomain()

    // On release build this will return error until services have published the new beta, daemon
    // will get 404 until the api have been published, thus we need to ignore error downstream.
    private suspend fun getVersionInfo(): Either<GetVersionInfoError, ModelAppVersionInfo> =
        Either.catch { grpc.GetVersionInfo().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Get version info error") }
            .mapLeft { GetVersionInfoError.Unknown(it) }

    private suspend fun getCurrentApiAccessMethod(): ApiAccessMethodSetting =
        grpc.GetCurrentApiAccessMethod().executeWithRetry(Unit).toDomain()

    suspend fun logoutAccount(): Either<LogoutAccountError, Unit> =
        Either.catch { grpc.LogoutAccount().executeWithRetry("android-ui".toStringValue()) }
            .onLeft { Logger.e("Logout account error") }
            .mapLeft(LogoutAccountError::Unknown)

    suspend fun loginAccount(accountNumber: AccountNumber): Either<LoginAccountError, Unit> =
        Either.catch { grpc.LoginAccount().executeWithRetry(accountNumber.value.toStringValue()) }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.UNAUTHENTICATED -> LoginAccountError.InvalidAccount
                    GrpcStatus.RESOURCE_EXHAUSTED if it.isTooManyRequests() ->
                        LoginAccountError.TooManyAttempts
                    GrpcStatus.RESOURCE_EXHAUSTED ->
                        LoginAccountError.MaxDevicesReached(accountNumber)
                    GrpcStatus.DEADLINE_EXCEEDED -> LoginAccountError.Timeout
                    GrpcStatus.INVALID_ARGUMENT -> LoginAccountError.InvalidInput(accountNumber)
                    GrpcStatus.UNAVAILABLE -> LoginAccountError.ApiUnreachable
                    else -> {
                        Logger.e("Unknown login account error")
                        LoginAccountError.Unknown(it)
                    }
                }
            }

    suspend fun deleteAccount(): Either<DeleteAccountError, Unit> =
        Either.catch { grpc.DeleteAccount().executeWithRetry(Unit) }
            .onLeft { Logger.e("Delete account error") }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.INVALID_ARGUMENT -> DeleteAccountError.AccountNumberDoesNotMatch
                    GrpcStatus.DEADLINE_EXCEEDED,
                    GrpcStatus.UNAVAILABLE -> DeleteAccountError.UnableToReachApi(it)
                    else -> {
                        Logger.e("Unknown delete account error")
                        DeleteAccountError.Unknown(it)
                    }
                }
            }

    suspend fun clearAccountHistory(): Either<ClearAccountHistoryError, Unit> =
        Either.catch { grpc.ClearAccountHistory().executeWithRetry(Unit) }
            .onLeft { Logger.e("Clear account history error") }
            .mapLeft(ClearAccountHistoryError::Unknown)

    suspend fun getAccountHistory(): Either<GetAccountHistoryError, AccountNumber?> =
        Either.catch {
                val history = grpc.GetAccountHistory().executeWithRetry(Unit)
                if (history.number != null) {
                    AccountNumber(history.number.value)
                } else {
                    null
                }
            }
            .onLeft { Logger.e("Get account history error") }
            .mapLeft(GetAccountHistoryError::Unknown)

    private suspend fun CoroutineScope.getInitialServiceState() {
        Logger.d { "Fetching initial service state" }
        awaitAll(
            async { _mutableTunnelState.update { getTunnelState() } },
            async { _mutableDeviceState.update { getDeviceState() } },
            async { _mutableSettings.update { getSettings() } },
            async { _mutableVersionInfo.update { getVersionInfo().getOrNull() } },
            async { _mutableRelayList.update { getRelayList() } },
            async { _mutableCurrentAccessMethod.update { getCurrentApiAccessMethod() } },
        )
    }

    suspend fun getAccountData(
        accountNumber: AccountNumber,
    ): Either<GetAccountDataError, AccountData> =
        Either.catch {
                grpc
                    .GetAccountData()
                    .executeWithRetry(accountNumber.value.toStringValue())
                    .toDomain(accountNumber)
            }
            .onLeft { Logger.e("Get account data error") }
            .mapLeft(GetAccountDataError::Unknown)

    suspend fun createAccount(): Either<CreateAccountError, AccountNumber> =
        Either.catch {
                val accountNumberStringValue = grpc.CreateNewAccount().executeWithRetry(Unit)
                AccountNumber(accountNumberStringValue.value)
            }
            .onLeft { Logger.e("Create account error ${it.message}") }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.RESOURCE_EXHAUSTED -> CreateAccountError.TooManyAttempts
                    GrpcStatus.UNAVAILABLE -> CreateAccountError.ApiUnreachable
                    GrpcStatus.DEADLINE_EXCEEDED -> CreateAccountError.TimeOut
                    else -> {
                        CreateAccountError.Unknown(it)
                    }
                }
            }

    suspend fun updateDnsContentBlockers(
        update: (DefaultDnsOptions) -> DefaultDnsOptions,
    ): Either<SetDnsOptionsError, Unit> =
        Either.catch {
                val currentDnsOptions = getSettings().tunnelOptions.dnsOptions
                val newDefaultDnsOptions = update(currentDnsOptions.defaultOptions)
                val updated = DnsOptions.defaultOptions.set(currentDnsOptions, newDefaultDnsOptions)
                grpc.SetDnsOptions().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set dns state error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun setDnsOptions(dnsOptions: ModelDnsOptions): Either<SetDnsOptionsError, Unit> =
        Either.catch { grpc.SetDnsOptions().executeWithRetry(dnsOptions.fromDomain()) }
            .onLeft { Logger.e("Set dns options error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun setDnsState(dnsState: ModelDnsState): Either<SetDnsOptionsError, Unit> =
        Either.catch {
                val currentDnsOptions = getSettings().tunnelOptions.dnsOptions
                val updated = DnsOptions.state.set(currentDnsOptions, dnsState)
                grpc.SetDnsOptions().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set dns state error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun setCustomDns(index: Int, address: InetAddress): Either<SetDnsOptionsError, Unit> =
        Either.catch {
                val currentDnsOptions = getSettings().tunnelOptions.dnsOptions
                val updatedDnsOptions =
                    DnsOptions.customOptions.addresses
                        .index(Index.list(), index)
                        .set(currentDnsOptions, address)

                grpc.SetDnsOptions().executeWithRetry(updatedDnsOptions.fromDomain())
            }
            .onLeft { Logger.e("Set custom dns error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun addCustomDns(address: InetAddress): Either<SetDnsOptionsError, Int> =
        Either.catch {
                val currentDnsOptions = getSettings().tunnelOptions.dnsOptions
                val updatedDnsOptions = currentDnsOptions.copy {
                    DnsOptions.customOptions.addresses set
                        currentDnsOptions.customOptions.addresses + address
                    // If it is the first address, then turn on Custom Dns
                    DnsOptions.state set
                        if (currentDnsOptions.customOptions.addresses.isEmpty()) DnsState.Custom
                        else currentDnsOptions.state
                }
                grpc.SetDnsOptions().executeWithRetry(updatedDnsOptions.fromDomain())
                updatedDnsOptions.customOptions.addresses.lastIndex
            }
            .onLeft { Logger.e("Add custom dns error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun deleteCustomDns(index: Int): Either<SetDnsOptionsError, Unit> =
        Either.catch {
                val currentDnsOptions = getSettings().tunnelOptions.dnsOptions
                val mutableAddresses = currentDnsOptions.customOptions.addresses.toMutableList()
                mutableAddresses.removeAt(index)

                val updatedDnsOptions = currentDnsOptions.copy {
                    DnsOptions.customOptions.addresses set mutableAddresses.toList()
                    // If it is the last address, then turn off Custom Dns
                    DnsOptions.state set
                        if (mutableAddresses.isEmpty()) DnsState.Default
                        else currentDnsOptions.state
                }
                grpc.SetDnsOptions().executeWithRetry(updatedDnsOptions.fromDomain())
            }
            .onLeft { Logger.e("Delete custom dns error") }
            .mapLeft(SetDnsOptionsError::Unknown)

    suspend fun setWireguardMtu(value: Int): Either<SetWireguardMtuError, Unit> =
        Either.catch { grpc.SetWireguardMtu().executeWithRetry(value.toUInt32Value()) }
            .onLeft { Logger.e("Set wireguard mtu error") }
            .mapLeft(SetWireguardMtuError::Unknown)

    suspend fun resetWireguardMtu(): Either<SetWireguardMtuError, Unit> =
        Either.catch { grpc.SetWireguardMtu().executeWithRetry(WireUInt32Value()) }
            .onLeft { Logger.e("Reset wireguard mtu error") }
            .mapLeft(SetWireguardMtuError::Unknown)

    suspend fun setWireguardQuantumResistant(
        value: ModelQuantumResistantState,
    ): Either<SetWireguardQuantumResistantError, Unit> =
        Either.catch { grpc.SetQuantumResistantTunnel().executeWithRetry(value.fromDomain()) }
            .onLeft { Logger.e("Set wireguard quantum resistant error") }
            .mapLeft(SetWireguardQuantumResistantError::Unknown)

    suspend fun setObfuscation(value: ObfuscationMode): Either<SetObfuscationOptionsError, Unit> =
        Either.catch {
                val updatedObfuscationSettings =
                    ObfuscationSettings.selectedObfuscationMode.modify(
                        getSettings().obfuscationSettings,
                    ) {
                        value
                    }
                grpc
                    .SetObfuscationSettings()
                    .executeWithRetry(updatedObfuscationSettings.fromDomain())
            }
            .onLeft { Logger.e("Set obfuscation error") }
            .mapLeft(SetObfuscationOptionsError::Unknown)

    suspend fun setWireguardObfuscationPort(
        portConstraint: Constraint<Port>,
    ): Either<SetObfuscationOptionsError, Unit> =
        Either.catch {
                val updatedSettings =
                    ObfuscationSettings.wireguardPort.modify(getSettings().obfuscationSettings) {
                        portConstraint
                    }
                grpc.SetObfuscationSettings().executeWithRetry(updatedSettings.fromDomain())
            }
            .onLeft { Logger.e("Set wireguard port error") }
            .mapLeft(SetObfuscationOptionsError::Unknown)

    suspend fun setUdp2TcpObfuscationPort(
        portConstraint: Constraint<Port>,
    ): Either<SetObfuscationOptionsError, Unit> =
        Either.catch {
                val updatedSettings =
                    ObfuscationSettings.udp2tcp.modify(getSettings().obfuscationSettings) {
                        it.copy(port = portConstraint)
                    }
                grpc.SetObfuscationSettings().executeWithRetry(updatedSettings.fromDomain())
            }
            .onLeft { Logger.e("Set obfuscation port error") }
            .mapLeft(SetObfuscationOptionsError::Unknown)

    suspend fun setShadowsocksObfuscationPort(
        portConstraint: Constraint<Port>,
    ): Either<SetObfuscationOptionsError, Unit> =
        Either.catch {
                val updatedSettings =
                    ObfuscationSettings.shadowsocks.modify(getSettings().obfuscationSettings) {
                        it.copy(port = portConstraint)
                    }
                grpc.SetObfuscationSettings().executeWithRetry(updatedSettings.fromDomain())
            }
            .mapLeft(SetObfuscationOptionsError::Unknown)

    suspend fun setLwoObfuscationPort(
        portConstraint: Constraint<Port>,
    ): Either<SetObfuscationOptionsError, Unit> =
        Either.catch {
                val updatedSettings =
                    ObfuscationSettings.lwo.modify(getSettings().obfuscationSettings) {
                        it.copy(port = portConstraint)
                    }
                grpc.SetObfuscationSettings().executeWithRetry(updatedSettings.fromDomain())
            }
            .mapLeft(SetObfuscationOptionsError::Unknown)

    suspend fun setAllowLan(allow: Boolean): Either<SetAllowLanError, Unit> =
        Either.catch { grpc.SetAllowLan().executeWithRetry(allow.toBoolValue()) }
            .onLeft { Logger.e("Set allow lan error") }
            .mapLeft(SetAllowLanError::Unknown)

    suspend fun setDaitaEnabled(enabled: Boolean): Either<SetDaitaSettingsError, Unit> =
        Either.catch { grpc.SetEnableDaita().executeWithRetry(enabled.toBoolValue()) }
            .mapLeft(SetDaitaSettingsError::Unknown)

    suspend fun setRelayLocation(location: ModelRelayItemId): Either<SetRelayLocationError, Unit> =
        Either.catch {
                val currentRelaySettings = getSettings().relaySettings
                val updatedRelaySettings =
                    RelaySettings.relayConstraints.location.set(
                        currentRelaySettings,
                        Constraint.Only(location),
                    )
                grpc.SetRelaySettings().executeWithRetry(updatedRelaySettings.fromDomain())
            }
            .onLeft { Logger.e("Set relay location error") }
            .mapLeft(SetRelayLocationError::Unknown)

    suspend fun setRelayLocationMultihop(
        multihopMode: MultihopMode,
        entry: RelayItemId?,
        exit: RelayItemId,
    ): Either<SetRelayLocationError, Unit> =
        Either.catch {
                val currentRelaySettings = getSettings().relaySettings

                val updatedRelaySettings = currentRelaySettings.copy {
                    inside(RelaySettings.relayConstraints) {
                        RelayConstraints.location set Constraint.Only(exit)
                        if (entry != null) {
                            RelayConstraints.wireguardConstraints.entryLocation set
                                Constraint.Only(entry)
                        }
                        RelayConstraints.wireguardConstraints.multihop set multihopMode
                    }
                }
                grpc.SetRelaySettings().executeWithRetry(updatedRelaySettings.fromDomain())
            }
            .onLeft { Logger.e("Set relay multihop error") }
            .mapLeft(SetRelayLocationError::Unknown)

    suspend fun createCustomList(
        name: CustomListName,
        locations: List<GeoLocationId> = emptyList(),
    ): Either<CreateCustomListError, CustomListId> =
        Either.catch {
                grpc
                    .CreateCustomList()
                    .executeWithRetry(
                        NewCustomList(
                            name = name.value,
                            locations = locations.map(GeoLocationId::fromDomain),
                        ),
                    )
            }
            .map { CustomListId(it.value) }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.ALREADY_EXISTS -> CustomListAlreadyExists
                    else -> {
                        Logger.e("Unknown create custom list error")
                        UnknownCustomListError(it)
                    }
                }
            }

    suspend fun updateCustomList(customList: ModelCustomList): Either<UpdateCustomListError, Unit> =
        Either.catch { grpc.UpdateCustomList().executeWithRetry(customList.fromDomain()) }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.ALREADY_EXISTS -> NameAlreadyExists(customList.name)
                    else -> {
                        Logger.e("Unknown update custom list error")
                        UnknownCustomListError(it)
                    }
                }
            }

    suspend fun deleteCustomList(id: CustomListId): Either<DeleteCustomListError, Unit> =
        Either.catch { grpc.DeleteCustomList().executeWithRetry(id.value.toStringValue()) }
            .onLeft { Logger.e("Delete custom list error") }
            .mapLeft(::UnknownCustomListError)

    suspend fun clearAllRelayOverrides(): Either<ClearAllOverridesError, Unit> =
        Either.catch { grpc.ClearAllRelayOverrides().executeWithRetry(Unit) }
            .onLeft { Logger.e("Clear all relay overrides error") }
            .mapLeft(ClearAllOverridesError::Unknown)

    suspend fun applySettingsPatch(json: String): Either<SettingsPatchError, Unit> =
        Either.catch { grpc.ApplyJsonSettings().executeWithRetry(json.toStringValue()) }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    // Currently we only get invalid argument errors from daemon via gRPC
                    GrpcStatus.INVALID_ARGUMENT -> SettingsPatchError.ParsePatch
                    else -> {
                        Logger.e("Unknown apply settings patch error")
                        SettingsPatchError.ApplyPatch
                    }
                }
            }

    private fun RelayHopType.ownership(): Lens<RelaySettings, Constraint<ModelOwnership>> =
        when (this) {
            RelayHopType.ENTRY -> RelaySettings.relayConstraints.wireguardConstraints.entryOwnership
            RelayHopType.EXIT -> RelaySettings.relayConstraints.ownership
        }

    private fun RelayHopType.providers(): Lens<RelaySettings, Constraint<ModelProviders>> =
        when (this) {
            RelayHopType.ENTRY -> RelaySettings.relayConstraints.wireguardConstraints.entryProviders
            RelayHopType.EXIT -> RelaySettings.relayConstraints.providers
        }

    suspend fun setOwnershipAndProviders(
        ownershipConstraint: Constraint<ModelOwnership>,
        providersConstraint: Constraint<ModelProviders>,
        hopType: RelayHopType,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated = relaySettings.copy {
                    hopType.providers() set providersConstraint
                    hopType.ownership() set ownershipConstraint
                }
                val domain = updated.fromDomain()
                grpc.SetRelaySettings().executeWithRetry(domain)
            }
            .onLeft { Logger.e("Set ownership and providers error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun setOwnership(
        ownership: Constraint<ModelOwnership>,
        hopType: RelayHopType,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated = hopType.ownership().set(relaySettings, ownership)
                grpc.SetRelaySettings().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set ownership error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun setProviders(
        providersConstraint: Constraint<ModelProviders>,
        hopType: RelayHopType,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated = hopType.providers().set(relaySettings, providersConstraint)
                grpc.SetRelaySettings().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set providers error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun submitVoucher(
        voucher: VoucherCode,
    ): Either<RedeemVoucherError, RedeemVoucherSuccess> =
        Either.catch {
                grpc.SubmitVoucher().executeWithRetry(voucher.value.toStringValue()).toDomain()
            }
            .mapLeftStatus {
                when (it.grpcStatus) {
                    GrpcStatus.INVALID_ARGUMENT,
                    GrpcStatus.NOT_FOUND -> RedeemVoucherError.InvalidVoucher
                    GrpcStatus.ALREADY_EXISTS,
                    GrpcStatus.RESOURCE_EXHAUSTED -> RedeemVoucherError.VoucherAlreadyUsed
                    GrpcStatus.UNAVAILABLE -> RedeemVoucherError.ApiUnreachable
                    else -> {
                        Logger.e("Unknown submit voucher error")
                        RedeemVoucherError.Unknown(it)
                    }
                }
            }

    suspend fun initializePlayPurchase():
        Either<PlayPurchaseInitError, PlayExternalObfuscatedAccountId> =
        Either.catch { grpc.InitPlayPurchase().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Initialize play purchase error") }
            .mapLeft { PlayPurchaseInitError.OtherError }

    suspend fun verifyPlayPurchase(purchase: PlayPurchase): Either<PlayPurchaseVerifyError, Unit> =
        Either.catch { grpc.VerifyPlayPurchase().executeWithRetry(purchase.fromDomain()) }
            .onLeft { Logger.e("Verify play purchase error") }
            .mapLeftStatus { error ->
                when (error.grpcStatus) {
                    GrpcStatus.INVALID_ARGUMENT -> PlayPurchaseVerifyError.InvalidPurchase
                    GrpcStatus.UNAVAILABLE,
                    GrpcStatus.DEADLINE_EXCEEDED -> PlayPurchaseVerifyError.ApiUnreachable
                    else -> {
                        Logger.e("Unknown verify play purchase error code ${error.grpcStatus}")
                        PlayPurchaseVerifyError.OtherError
                    }
                }
            }

    suspend fun addSplitTunnelingApp(app: PackageName): Either<AddSplitTunnelingAppError, Unit> =
        Either.catch { grpc.AddSplitTunnelApp().executeWithRetry(app.value.toStringValue()) }
            .onLeft { Logger.e("Add split tunneling app error") }
            .mapLeft(AddSplitTunnelingAppError::Unknown)

    suspend fun removeSplitTunnelingApp(
        app: PackageName,
    ): Either<RemoveSplitTunnelingAppError, Unit> =
        Either.catch { grpc.RemoveSplitTunnelApp().executeWithRetry(app.value.toStringValue()) }
            .onLeft { Logger.e("Remove split tunneling app error") }
            .mapLeft(RemoveSplitTunnelingAppError::Unknown)

    suspend fun setSplitTunnelingState(
        enabled: Boolean,
    ): Either<RemoveSplitTunnelingAppError, Unit> =
        Either.catch { grpc.SetSplitTunnelState().executeWithRetry(enabled.toBoolValue()) }
            .onLeft { Logger.e("Set split tunneling state error") }
            .mapLeft(RemoveSplitTunnelingAppError::Unknown)

    suspend fun getWebsiteAuthToken(): Either<Throwable, WebsiteAuthToken> =
        Either.catch { grpc.GetWwwAuthToken().executeWithRetry(Unit) }
            .onLeft { Logger.e("Get website auth token error") }
            .map { WebsiteAuthToken.fromString(it.value) }

    suspend fun addApiAccessMethod(
        newAccessMethodSetting: NewAccessMethodSetting,
    ): Either<AddApiAccessMethodError, ApiAccessMethodId> =
        Either.catch {
                grpc.AddApiAccessMethod().executeWithRetry(newAccessMethodSetting.fromDomain())
            }
            .onLeft { Logger.e("Add api access method error") }
            .mapLeft(AddApiAccessMethodError::Unknown)
            .map { ApiAccessMethodId.fromString(it.value) }

    suspend fun removeApiAccessMethod(
        apiAccessMethodId: ApiAccessMethodId,
    ): Either<RemoveApiAccessMethodError, Unit> =
        Either.catch {
                grpc.RemoveApiAccessMethod().executeWithRetry(apiAccessMethodId.fromDomain())
            }
            .onLeft { Logger.e("Remove api access method error") }
            .mapLeft(RemoveApiAccessMethodError::Unknown)

    suspend fun setApiAccessMethod(
        apiAccessMethodId: ApiAccessMethodId,
    ): Either<SetApiAccessMethodError, Unit> =
        Either.catch { grpc.SetApiAccessMethod().executeWithRetry(apiAccessMethodId.fromDomain()) }
            .onLeft { Logger.e("Set api access method error") }
            .mapLeft(SetApiAccessMethodError::Unknown)

    suspend fun updateApiAccessMethod(
        apiAccessMethodSetting: ApiAccessMethodSetting,
    ): Either<UpdateApiAccessMethodError, Unit> =
        Either.catch {
                grpc.UpdateApiAccessMethod().executeWithRetry(apiAccessMethodSetting.fromDomain())
            }
            .onLeft { Logger.e("Update api access method error") }
            .mapLeft(::UnknownApiAccessMethodError)

    suspend fun testCustomApiAccessMethod(
        customProxy: ApiAccessMethod.CustomProxy,
    ): Either<TestApiAccessMethodError, Unit> =
        Either.catch { grpc.TestCustomApiAccessMethod().executeWithRetry(customProxy.fromDomain()) }
            .onLeft { Logger.e("Test custom api access method error") }
            .mapLeftStatus { TestApiAccessMethodError.Grpc }
            .flatMap {
                if (!it.value) TestApiAccessMethodError.CouldNotAccess.left() else Unit.right()
            }

    suspend fun testApiAccessMethodById(
        apiAccessMethodId: ApiAccessMethodId,
    ): Either<TestApiAccessMethodError, Unit> =
        Either.catch {
                grpc.TestApiAccessMethodById().executeWithRetry(apiAccessMethodId.fromDomain())
            }
            .onLeft { Logger.e("Test api access method error") }
            .mapLeftStatus { TestApiAccessMethodError.Grpc }
            .flatMap {
                if (!it.value) TestApiAccessMethodError.CouldNotAccess.left() else Unit.right()
            }

    suspend fun setMultihop(mode: MultihopMode): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated =
                    RelaySettings.relayConstraints.wireguardConstraints.multihop.set(
                        relaySettings,
                        mode,
                    )
                grpc.SetRelaySettings().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set multihop error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun setEntryLocation(
        entryLocation: Constraint<RelayItemId>,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated =
                    RelaySettings.relayConstraints.wireguardConstraints.entryLocation.set(
                        relaySettings,
                        entryLocation,
                    )
                grpc.SetRelaySettings().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set multihop error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun setDeviceIpVersion(
        ipVersion: Constraint<IpVersion>,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val relaySettings = getSettings().relaySettings
                val updated =
                    RelaySettings.relayConstraints.wireguardConstraints.ipVersion.set(
                        relaySettings,
                        ipVersion,
                    )
                grpc.SetRelaySettings().executeWithRetry(updated.fromDomain())
            }
            .onLeft { Logger.e("Set multihop error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun setIpv6Enabled(enabled: Boolean): Either<SetDaitaSettingsError, Unit> =
        Either.catch { grpc.SetEnableIpv6().executeWithRetry(enabled.toBoolValue()) }
            .mapLeft(SetDaitaSettingsError::Unknown)

    suspend fun setRecentsEnabled(enabled: Boolean): Either<SetWireguardConstraintsError, Unit> =
        Either.catch { grpc.SetEnableRecents().executeWithRetry(enabled.toBoolValue()) }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun updateRelayLocations(): Either<UpdateRelayLocationsError, Unit> =
        Either.catch { grpc.UpdateRelayLocations().executeWithRetry(Unit) }
            .mapLeft(UpdateRelayLocationsError::Unknown)

    suspend fun setMultihopAndEntryLocation(
        mode: MultihopMode,
        entryLocation: Constraint<RelayItemId>,
    ): Either<SetWireguardConstraintsError, Unit> =
        Either.catch {
                val currentRelaySettings = getSettings().relaySettings
                val updatedRelaySettings = currentRelaySettings.copy {
                    inside(RelaySettings.relayConstraints.wireguardConstraints) {
                        WireguardConstraints.entryLocation set entryLocation
                        WireguardConstraints.multihop set mode
                    }
                }
                grpc.SetRelaySettings().executeWithRetry(updatedRelaySettings.fromDomain())
            }
            .onLeft { Logger.e("Set multihop error") }
            .mapLeft(SetWireguardConstraintsError::Unknown)

    suspend fun getShadowsocksCiphers(): Either<GetShadowsocksCiphersError, List<Cipher>> =
        Either.catch { grpc.ShadowsocksCiphers().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Get all shadowsocks ciphers error") }
            .mapLeft(GetShadowsocksCiphersError::Unknown)

    suspend fun getMigrationEvent(): Either<GetMigrationEventError, SplitFilterMigration> =
        Either.catch { grpc.GetMigrationEvent().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Get migration event error") }
            .mapLeft(GetMigrationEventError::Unknown)

    suspend fun clearMigrationMessage(): Either<ClearMigrationMessageError, Unit> =
        Either.catch { grpc.ClearMigrationMessage().executeWithRetry(Unit) }
            .onLeft { Logger.e("Clear migration message error") }
            .mapLeft(ClearMigrationMessageError::Unknown)

    suspend fun getCustomVpnStats(): Either<GetCustomVpnConfigError, ModelTunnelStats> =
        Either.catch { grpc.GetCustomVpnStats().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Get custom vpn stats error") }
            .mapLeft { GetCustomVpnConfigError.Unknown }

    suspend fun getCustomVpnSettings():
        Either<GetCustomVpnConfigError.Unknown, List<ModelCustomVpnConfig>> =
        Either.catch { grpc.GetCustomVpnSettings().executeWithRetry(Unit).toDomain() }
            .onLeft { Logger.e("Get custom vpn error") }
            .mapLeft { GetCustomVpnConfigError.Unknown }

    suspend fun setCustomVpnConfig(
        config: ModelCustomVpnConfig,
    ): Either<SetCustomVpnConfigError, Unit> =
        Either.catch { grpc.SetCustomVpnConfig().executeWithRetry(config.fromDomain()) }
            .onLeft { Logger.e("Set custom VPN config error", it) }
            .mapLeft { SetCustomVpnConfigError.Unknown(it) }
            .flatMap { it.toResult() }

    /** Remove the custom VPN config. The daemon interprets an empty config as removal. */
    suspend fun clearCustomVpn(): Either<SetCustomVpnConfigError, Unit> =
        Either.catch { grpc.ClearCustomVpnSettings().executeWithRetry(Unit) }
            .onLeft { Logger.e("Clear custom VPN config error", it) }
            .mapLeft { SetCustomVpnConfigError.Unknown(it) }
            .flatMap { it.toResult() }

    /**
     * Parse and store a wg-quick formatted custom VPN config on the daemon side.
     *
     * The daemon parses the `wg-quick` body, and persists the resulting config and name.
     */
    suspend fun importCustomVpnConfig(
        name: String,
        config: String,
    ): Either<SetCustomVpnConfigError, Unit> =
        Either.catch {
                grpc
                    .ImportCustomVpnConfig()
                    .executeWithRetry(CustomVpnRawImport(name = name, wireguard_config = config))
            }
            .onLeft { Logger.e("Import custom VPN config error", it) }
            .mapLeft { SetCustomVpnConfigError.Unknown(it) }
            .flatMap { it.toResult() }

    @Suppress("UnreachableCode")
    private fun CustomVpnConfigError.toResult(): Either<SetCustomVpnConfigError, Unit> =
        if (error.isEmpty()) {
            Unit.right()
        } else {
            Logger.e("Custom VPN config error: $error")
            SetCustomVpnConfigError.Unknown(Throwable(error)).left()
        }

    private fun Boolean.toBoolValue() = WireBoolValue(this)

    private fun String.toStringValue() = WireStringValue(this)

    private fun Int.toUInt32Value() = WireUInt32Value(this)

    private inline fun <B, C> Either<Throwable, B>.mapLeftStatus(
        f: (GrpcException) -> C,
    ): Either<C, B> = mapLeft {
        if (it is GrpcException) {
            f(it)
        } else {
            throw it
        }
    }

    private fun socketClient(rpcSocketFile: File): OkHttpClient {
        return OkHttpClient.Builder()
            .socketFactory(socketFactory = UnixDomainSocketFactory(rpcSocketFile))
            .dispatcher(
                Dispatcher().apply {
                    // Explicitly set maxRequests and maxRequestsPerHost to the same value
                    // since all traffic will be to the same dummy host.
                    maxRequests = MAX_GRPC_REQUESTS
                    maxRequestsPerHost = MAX_GRPC_REQUESTS
                },
            )
            .callTimeout(timeout = 0, TimeUnit.MILLISECONDS)
            .readTimeout(timeout = 0, TimeUnit.MILLISECONDS)
            .connectTimeout(timeout = 0, TimeUnit.MILLISECONDS)
            .writeTimeout(timeout = 0, TimeUnit.MILLISECONDS)
            .webSocketCloseTimeout(timeout = 0, TimeUnit.MILLISECONDS)
            .protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE))
            .eventListener(connectionListener)
            // We need to disable proxy for the okhttp client, otherwise it will try to use the
            // system proxy settings, which can interfere with calls to the daemon.
            .proxy(Proxy.NO_PROXY)
            .addInterceptor(
                HttpLoggingInterceptor { message -> Logger.withTag("grpc").d(message) }
                    // BODY level must not be used with gRPC streaming calls: HttpLoggingInterceptor
                    // does not recognize application/grpc as a streaming content-type (only
                    // text/event-stream), so it calls source.request(Long.MAX_VALUE) on the
                    // response body, which blocks the OkHttp callback thread indefinitely and
                    // prevents Wire's onResponse from ever being invoked.
                    .also {
                        it.level =
                            if (extensiveLogging) {
                                HttpLoggingInterceptor.Level.HEADERS
                            } else {
                                HttpLoggingInterceptor.Level.NONE
                            }
                    },
            )
            .build()
    }

    private fun GrpcException.isTooManyRequests() = grpcMessage == TOO_MANY_REQUESTS

    companion object {
        private const val BASE_URL = "http://127.0.0.1/"

        // The message from the daemon gets url encoded so the checked message needs to be as well.
        private const val TOO_MANY_REQUESTS = "429%20Too%20Many%20Requests"
        // Explicit GRPC dispatcher request limit set to the same value as the default global max
        // value. In our case we set the same global max and per-host max (which is 5 by default).
        // https://github.com/lysine-dev/okhttp/blob/c3179301fc7d0266c5bf154870c2b0b9da01e7e7/okhttp/src/commonJvmAndroid/kotlin/okhttp3/Dispatcher.kt#L53
        private const val MAX_GRPC_REQUESTS = 64

        private val SUBSCRIBE_EVENTS_ERROR_DELAY = 3.seconds
    }
}

sealed interface PartitionRelaysError {
    data class Unknown(val error: Throwable) : PartitionRelaysError
}

sealed interface GrpcConnectivityState {
    data object Connecting : GrpcConnectivityState

    data object Ready : GrpcConnectivityState

    data object Failed : GrpcConnectivityState

    data object Closed : GrpcConnectivityState
}
