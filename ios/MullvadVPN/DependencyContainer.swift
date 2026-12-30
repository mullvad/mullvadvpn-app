// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import BackgroundTasks
import DependencyContainer
import MullvadLogging
import MullvadMockData
import MullvadREST
import MullvadRustRuntime
import MullvadSettings
import MullvadTypes
import Synchronization
import UIKit

extension Container {
    private var containerURL: Recipe<URL> {
        singleton { ApplicationConfiguration.containerURL }
    }

    var tunnelStore: Recipe<TunnelStore> {
        singleton { TunnelStore(application: self.backgroundTaskProvider()) }
    }

    var tunnelManager: Recipe<TunnelManager> {
        singleton {
            TunnelManager(
                backgroundTaskProvider: self.backgroundTaskProvider(),
                tunnelStore: self.tunnelStore(),
                relayCacheTracker: self.relayCacheTracker(),
                accountsProxy: self.accountsProxy(),
                devicesProxy: self.devicesProxy(),
                apiProxy: self.apiProxy(),
                relaySelector: self.relaySelector(),
                settingsManager: self.settingsManager()
            )
        }
    }

    var proxyFactory: Recipe<ProxyFactoryProtocol> {
        var createTransportProvider: @Sendable () -> (REST.AnyAPITransportProvider) {
            {
                REST
                    .AnyAPITransportProvider {
                        let apiRequestFactory = MullvadApiRequestFactory(
                            apiContext: self.apiContext(),
                            encoder: REST.Coding.makeJSONEncoder()
                        )
                        let monitor = APITransportMonitor(
                            tunnelManager: self.tunnelManager(),
                            tunnelStore: self.tunnelStore(),
                            requestFactory: apiRequestFactory
                        )
                        return await monitor.makeTransport()
                    }
            }
        }
        return singleton {
            REST.ProxyFactory.makeProxyFactory(
                apiTransportProvider: createTransportProvider()
            )
        }
        .on(.screenshotTests) {
            MockProxyFactory.makeProxyFactory(
                apiTransportProvider: createTransportProvider()
            )
        }
    }

    var shadowsocksCache: Recipe<ShadowsocksConfigurationCache> {
        singleton { ShadowsocksConfigurationCache(cacheDirectory: self.containerURL()) }
    }

    var ipOverrideWrapper: Recipe<IPOverrideWrapper> {
        singleton {
            IPOverrideWrapper(
                relayCache: RelayCache(cacheDirectory: self.containerURL()),
                ipOverrideRepository: self.ipOverrideRepository()
            )
        }
    }

    @MainActor
    var storePaymentManager: Recipe<StorePaymentManager> {
        singleton {
            StorePaymentManager(
                interactor: StorePaymentManagerInteractor(
                    tunnelManager: self.tunnelManager(),
                    apiProxy: self.apiProxy(),
                    accountProxy: self.accountsProxy()
                ))
        }
    }

    var backgroundTaskProvider: Recipe<BackgroundTaskProvider> {
        singleton {
            BackgroundTaskProvider(
                backgroundTimeRemaining: UIApplicationContainer.uiApplication.backgroundTimeRemaining,
                application: UIApplicationContainer.uiApplication
            )
        }
    }

    var relayCacheTracker: Recipe<RelayCacheTrackerProtocol> {
        singleton {
            RelayCacheTracker(
                relayCache: self.ipOverrideWrapper(),
                backgroundTaskProvider: self.backgroundTaskProvider(),
                apiProxy: self.apiProxy()
            )
        }
    }

    var apiProxy: Recipe<APIQuerying> {
        singleton {
            self.proxyFactory().createAPIProxy()
        }
    }

    var devicesProxy: Recipe<DeviceHandling> {
        singleton {
            self.proxyFactory().createDevicesProxy()
        }
    }

    var accountsProxy: Recipe<RESTAccountHandling> {
        singleton {
            self.proxyFactory().createAccountsProxy()
        }
    }

    var apiContext: Recipe<ApiContextProtocol> {
        singleton {
            let opaqueAccessMethodSettingsWrapper = initAccessMethodSettingsWrapper(
                methods: self.accessMethodRepository().fetchAll()
            )
            let shadowsocksRelaySelector = ShadowsocksRelaySelector(
                relayCache: self.ipOverrideWrapper()
            )
            let tunnelSettings = (try? self.settingsManager().readSettings()) ?? LatestTunnelSettings()

            let shadowsocksLoader = ShadowsocksLoader(
                cache: self.shadowsocksCache(),
                relaySelector: shadowsocksRelaySelector,
                tunnelSettings: tunnelSettings,
                settingsUpdater: self.tunnelSettingsUpdater()
            )
            return ApiContext(
                host: REST.defaultAPIHostname,
                address: REST.defaultAPIEndpoint.description,
                amIMullvadHostIpv4: "ipv4.\(REST.amIMullvadHostname)",
                amIMullvadHostIpv6: "ipv6.\(REST.amIMullvadHostname)",
                domain: REST.encryptedDNSHostname,
                domainFronting: REST.domainFronting,
                sigsumTrustedKeys: REST.sigsumTrustedKeys,
                shadowsocksProvider: shadowsocksLoader,
                accessMethodWrapper: opaqueAccessMethodSettingsWrapper,
                accessMethodChangeListeners: [
                    self.accessMethodRepository(), ShadowsocksCacheCleaner(cache: self.shadowsocksCache()),
                ]
            )
        }
    }

    /// Fired by `AppDelegate` whenever `TunnelManager` reports new tunnel settings.
    var tunnelSettingsListener: Recipe<TunnelSettingsListener> {
        singleton { TunnelSettingsListener() }
    }

    var tunnelSettingsUpdater: Recipe<SettingsUpdater> {
        singleton { SettingsUpdater(listener: self.tunnelSettingsListener()) }
    }

    /// Forwards access method changes made in the UI to the Rust API context.
    /// Must be resolved and kept alive for the lifetime of the app.
    var accessMethodReceiver: Recipe<MullvadAccessMethodReceiver> {
        singleton {
            let repository = self.accessMethodRepository()
            return MullvadAccessMethodReceiver(
                apiContext: self.apiContext(),
                validShadowsocksCiphers: repository.shadowsocksCiphers,
                accessMethodsDataSource: repository.accessMethodsPublisher,
                requestDataSource: repository.requestAccessMethodPublisher
            )
        }
    }

    var addressCacheUpdateScheduler: Recipe<AddressCacheUpdateScheduler> {
        singleton {
            AddressCacheUpdateScheduler(
                backgroundTaskProvider: self.backgroundTaskProvider(),
                apiProxy: self.apiProxy(),
                apiContext: self.apiContext()
            )
        }
    }

    var outgoingConnectionService: Recipe<OutgoingConnectionServiceHandling> {
        singleton {
            OutgoingConnectionService(
                outgoingConnectionProxy: OutgoingConnectionProxy(apiContext: self.apiContext())
            )
        }
    }

    var appPreferences: Recipe<AppPreferences> {
        singleton {
            AppPreferences()
        }
    }

    var accessMethodRepository: Recipe<AccessMethodRepositoryProtocol & MullvadAccessMethodChangeListening> {
        singleton {
            AccessMethodRepository(
                shadowsocksCiphers: ShadowsocksCipherService().getCiphers(),
                settingsStore: self.settingsManager().store
            )
        }
    }

    var ipOverrideRepository: Recipe<IPOverrideRepositoryProtocol> {
        singleton {
            IPOverrideRepository(
                settingsStore: self.settingsManager().store
            )
        }
    }

    var relaySelector: Recipe<RelaySelectorProtocol> {
        singleton {
            RelaySelectorWrapper(
                relayCache: self.ipOverrideWrapper()
            )
        }
    }

    var breadcrumbsProvider: Recipe<BreadcrumbsProvider> {
        singleton {
            BreadcrumbsProvider()
        }
    }

    var settingsManager: Recipe<SettingsManager> {
        singleton {
            SettingsManager()
        }
    }

    var migratedSettingsListener: Recipe<MigratedSettingsPropagation> {
        singleton {
            MigratedSettingsListener()
        }
    }

    var inAppLogObserver: Recipe<InAppLogBlockObserver> {
        singleton {
            InAppLogBlockObserver()
        }
    }

    var logRedactor: Recipe<LogRedacting> {
        singleton {
            RustLogRedactor(
                containerPaths: [ApplicationConfiguration.containerURL.path]
            )
        }
    }

    var notificationSettingsListener: Recipe<NotificationSettingsPropagation> {
        singleton {
            NotificationSettingsListener()
        }
    }

    var launchArguments: Recipe<LaunchArguments> {
        singleton {
            LaunchArguments()
        }
    }
}

extension RuntimeContext {
    static let screenshotTests = RuntimeContext {
        Container.main.launchArguments().target == .screenshots
    }

    static let preview = RuntimeContext {
        ProcessInfo.processInfo.environment["XCODE_RUNNING_FOR_PREVIEWS"] == "1"
    }
}

/// This class is used to hold a nonisolated reference to the UIApplication
class UIApplicationContainer {
    nonisolated(unsafe) static var uiApplication: UIApplication!
    @MainActor
    static func start() {
        self.uiApplication = UIApplication.shared
    }
}
