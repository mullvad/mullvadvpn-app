import * as grpcTypes from 'management-interface/management-interface/grpc-types';

import {
  AccessMethod,
  AccessMethodSetting,
  AfterDisconnect,
  ApiAccessMethodSettings,
  AuthFailedError,
  BridgesMethod,
  ConnectionConfig,
  Constraint,
  CustomLists,
  CustomProxy,
  DaemonAppUpgradeError,
  DaemonAppUpgradeEvent,
  DaemonEvent,
  DeviceEvent,
  DeviceState,
  DirectMethod,
  DomainFronting,
  EncryptedDnsProxy,
  EndpointObfuscationType,
  ErrorStateCause,
  ErrorStateDetails,
  FeatureIndicator,
  FirewallPolicyError,
  FirewallPolicyErrorType,
  IAppVersionInfo,
  ICustomList,
  IDevice,
  IObfuscationEndpoint,
  IpVersion,
  IRelayListCity,
  IRelayListCountry,
  IRelayListHostname,
  IRelayListWithEndpointData,
  IRelaySettingsNormal,
  ISettings,
  ITunnelOptions,
  ITunnelStateRelayInfo,
  IWireguardConstraints,
  IWireguardEndpointData,
  LoggedInDeviceState,
  LoggedOutDeviceState,
  MultihopMode,
  NewAccessMethodSetting,
  NewCustomList,
  ObfuscationSettings,
  ObfuscationType,
  Ownership,
  Quic,
  type Recents,
  RelayLocation,
  RelayLocationGeographical,
  RelayProtocol,
  RelaySettings,
  type SettingsMigration,
  type ShadowsocksCipher,
  SocksAuth,
  type SplitFilterMigrationScenario,
  TunnelParameterError,
  TunnelState,
  wrapConstraint,
} from '../shared/daemon-rpc-types';
import { parseChangelog } from './changelog';

export class ResponseParseError extends Error {
  constructor(message: string) {
    super(message);
  }
}

export function unwrapConstraint<T>(constraint: Constraint<T> | undefined): T | undefined {
  if (constraint !== undefined && constraint !== 'any') {
    return constraint.only;
  }
  return undefined;
}

export function convertFromRelayList(relayList: grpcTypes.RelayList): IRelayListWithEndpointData {
  return {
    relayList: {
      countries: relayList
        .getCountriesList()
        .map((country: grpcTypes.RelayListCountry) => convertFromRelayListCountry(country)),
    },
    wireguardEndpointData: convertWireguardEndpointData(relayList.getEndpointData()!),
  };
}

function convertWireguardEndpointData(
  data: grpcTypes.WireguardEndpointData,
): IWireguardEndpointData {
  return {
    portRanges: data.getPortRangesList().map((range) => [range.getFirst(), range.getLast()]),
    udp2tcpPorts: data.getUdp2tcpPortsList(),
  };
}

function convertFromRelayListCountry(country: grpcTypes.RelayListCountry): IRelayListCountry {
  const countryObject = country.toObject();
  return {
    ...countryObject,
    cities: country.getCitiesList().map(convertFromRelayListCity),
  };
}

function convertFromRelayListCity(city: grpcTypes.RelayListCity): IRelayListCity {
  const cityObject = city.toObject();
  return {
    ...cityObject,
    relays: city.getRelaysList().map(convertFromRelayListRelay),
  };
}

function convertFromRelayListRelay(relay: grpcTypes.Relay): IRelayListHostname {
  const relayObject = relay.toObject();

  const endpointData = relayObject.endpointData;

  const daita = endpointData ? endpointData.daita : false;
  const quic = endpointData?.quic ? quicFromRelayType(endpointData.quic) : undefined;
  const lwo = endpointData ? endpointData.lwo : false;

  return {
    ...relayObject,
    daita,
    quic,
    lwo,
  };
}

function quicFromRelayType(quic: grpcTypes.Relay.WireguardEndpoint.Quic.AsObject): Quic {
  return {
    domain: quic.domain,
    token: quic.token,
    addrIn: quic.addrInList,
  };
}

function convertFromWireguardKey(publicKey: Uint8Array | string): string {
  if (typeof publicKey === 'string') {
    return publicKey;
  }
  return Buffer.from(publicKey).toString('base64');
}

function convertFromTransportProtocol(protocol: grpcTypes.TransportProtocol): RelayProtocol {
  const protocolMap: Record<grpcTypes.TransportProtocol, RelayProtocol> = {
    [grpcTypes.TransportProtocol.TCP]: 'tcp',
    [grpcTypes.TransportProtocol.UDP]: 'udp',
  };
  return protocolMap[protocol];
}

export function convertFromTunnelState(
  tunnelState: grpcTypes.TunnelState,
): TunnelState | undefined {
  const tunnelStateObject = tunnelState.toObject();
  switch (tunnelState.getStateCase()) {
    case grpcTypes.TunnelState.StateCase.STATE_NOT_SET:
      return undefined;
    case grpcTypes.TunnelState.StateCase.DISCONNECTED:
      return {
        state: 'disconnected',
        location: tunnelStateObject.disconnected!.disconnectedLocation,
        lockedDown: tunnelStateObject.disconnected!.lockedDown,
      };
    case grpcTypes.TunnelState.StateCase.DISCONNECTING: {
      const detailsMap: Record<grpcTypes.AfterDisconnect, AfterDisconnect> = {
        [grpcTypes.AfterDisconnect.NOTHING]: 'nothing',
        [grpcTypes.AfterDisconnect.BLOCK]: 'block',
        [grpcTypes.AfterDisconnect.RECONNECT]: 'reconnect',
      };
      return (
        tunnelStateObject.disconnecting && {
          state: 'disconnecting',
          details: detailsMap[tunnelStateObject.disconnecting.afterDisconnect],
        }
      );
    }
    case grpcTypes.TunnelState.StateCase.ERROR:
      return (
        tunnelStateObject.error?.errorState && {
          state: 'error',
          details: convertFromTunnelStateError(tunnelStateObject.error.errorState),
        }
      );
    case grpcTypes.TunnelState.StateCase.CONNECTING:
      return {
        state: 'connecting',
        details:
          tunnelStateObject.connecting?.relayInfo &&
          tunnelStateObject.connecting?.obfuscationMultiplexer &&
          convertFromTunnelStateRelayInfo(
            tunnelStateObject.connecting.relayInfo,
            convertFromObfuscationMultiplexer(tunnelStateObject.connecting.obfuscationMultiplexer),
          ),
        featureIndicators: convertFromFeatureIndicators(
          tunnelStateObject.connecting?.featureIndicators?.activeFeaturesList,
        ),
      };
    case grpcTypes.TunnelState.StateCase.CONNECTED: {
      const relayInfo =
        tunnelStateObject.connected?.relayInfo &&
        tunnelStateObject.connected?.selectedObfuscation &&
        convertFromTunnelStateRelayInfo(
          tunnelStateObject.connected.relayInfo,
          convertFromSelectedObfuscation(tunnelStateObject.connected.selectedObfuscation),
        );
      return (
        relayInfo && {
          state: 'connected',
          details: relayInfo,
          featureIndicators: convertFromFeatureIndicators(
            tunnelStateObject.connected?.featureIndicators?.activeFeaturesList,
          ),
        }
      );
    }
  }
}

function convertFromTunnelStateError(state: grpcTypes.ErrorState.AsObject): ErrorStateDetails {
  const baseError = {
    blockingError: state.blockingError && convertFromBlockingError(state.blockingError),
  };

  switch (state.cause) {
    case grpcTypes.ErrorState.Cause.AUTH_FAILED:
      return {
        ...baseError,
        cause: ErrorStateCause.authFailed,
        authFailedError: convertFromAuthFailedError(state.authFailedError),
      };
    case grpcTypes.ErrorState.Cause.TUNNEL_PARAMETER_ERROR:
      return {
        ...baseError,
        cause: ErrorStateCause.tunnelParameterError,
        parameterError: convertFromParameterError(state.parameterError),
      };
    case grpcTypes.ErrorState.Cause.SET_FIREWALL_POLICY_ERROR:
      return {
        ...baseError,
        cause: ErrorStateCause.setFirewallPolicyError,
        policyError: convertFromBlockingError(state.policyError!),
      };

    case grpcTypes.ErrorState.Cause.IS_OFFLINE:
      return {
        ...baseError,
        cause: ErrorStateCause.isOffline,
      };
    case grpcTypes.ErrorState.Cause.SET_DNS_ERROR:
      return {
        ...baseError,
        cause: ErrorStateCause.setDnsError,
      };
    case grpcTypes.ErrorState.Cause.IPV6_UNAVAILABLE:
      return {
        ...baseError,
        cause: ErrorStateCause.ipv6Unavailable,
      };
    case grpcTypes.ErrorState.Cause.START_TUNNEL_ERROR:
      return {
        ...baseError,
        cause: ErrorStateCause.startTunnelError,
      };
    case grpcTypes.ErrorState.Cause.CREATE_TUNNEL_DEVICE:
      return {
        ...baseError,
        cause: ErrorStateCause.createTunnelDeviceError,
        osError: state.createTunnelError,
      };
    case grpcTypes.ErrorState.Cause.SPLIT_TUNNEL_ERROR:
      return {
        ...baseError,
        cause: ErrorStateCause.splitTunnelError,
      };
    case grpcTypes.ErrorState.Cause.NEED_FULL_DISK_PERMISSIONS:
      return {
        ...baseError,
        cause: ErrorStateCause.needFullDiskPermissions,
      };
    // These are only ever created on Android
    case grpcTypes.ErrorState.Cause.INVALID_DNS_SERVERS:
    case grpcTypes.ErrorState.Cause.NOT_PREPARED:
    case grpcTypes.ErrorState.Cause.OTHER_ALWAYS_ON_APP:
    case grpcTypes.ErrorState.Cause.OTHER_LEGACY_ALWAYS_ON_VPN:
    case grpcTypes.ErrorState.Cause.INVALID_IPV6_CONFIG:
      throw new Error('Unsupported error state cause: ' + state.cause);
  }
}

function convertFromBlockingError(
  error: grpcTypes.ErrorState.FirewallPolicyError.AsObject,
): FirewallPolicyError {
  switch (error.type) {
    case grpcTypes.ErrorState.FirewallPolicyError.ErrorType.GENERIC:
      return { type: FirewallPolicyErrorType.generic };
    case grpcTypes.ErrorState.FirewallPolicyError.ErrorType.LOCKED: {
      const pid = error.lockPid;
      const name = error.lockName!;
      return { type: FirewallPolicyErrorType.locked, pid, name };
    }
  }
}

function convertFromAuthFailedError(error: grpcTypes.ErrorState.AuthFailedError): AuthFailedError {
  switch (error) {
    case grpcTypes.ErrorState.AuthFailedError.UNKNOWN:
      return AuthFailedError.unknown;
    case grpcTypes.ErrorState.AuthFailedError.INVALID_ACCOUNT:
      return AuthFailedError.invalidAccount;
    case grpcTypes.ErrorState.AuthFailedError.EXPIRED_ACCOUNT:
      return AuthFailedError.expiredAccount;
    case grpcTypes.ErrorState.AuthFailedError.TOO_MANY_CONNECTIONS:
      return AuthFailedError.tooManyConnections;
  }
}

function convertFromParameterError(
  error?: grpcTypes.ErrorState.GenerationError,
): TunnelParameterError {
  switch (error) {
    case grpcTypes.ErrorState.GenerationError.NO_MATCHING_RELAY:
    case grpcTypes.ErrorState.GenerationError.NO_MATCHING_RELAY_ENTRY:
    case grpcTypes.ErrorState.GenerationError.NO_MATCHING_RELAY_EXIT:
      return TunnelParameterError.noMatchingRelay;
    case grpcTypes.ErrorState.GenerationError.NO_MATCHING_BRIDGE_RELAY:
      return TunnelParameterError.noMatchingBridgeRelay;
    case grpcTypes.ErrorState.GenerationError.CUSTOM_TUNNEL_HOST_RESOLUTION_ERROR:
      return TunnelParameterError.customTunnelHostResolutionError;
    case grpcTypes.ErrorState.GenerationError.NETWORK_IPV4_UNAVAILABLE:
      return TunnelParameterError.ipv4Unavailable;
    case grpcTypes.ErrorState.GenerationError.NETWORK_IPV6_UNAVAILABLE:
      return TunnelParameterError.ipv6Unavailable;
    default:
      return TunnelParameterError.noMatchingRelay;
  }
}

function convertFromTunnelStateRelayInfo(
  state: grpcTypes.TunnelStateRelayInfo.AsObject,
  obfuscation: IObfuscationEndpoint[],
): ITunnelStateRelayInfo | undefined {
  if (state.tunnelEndpoint) {
    return {
      endpoint: {
        ...state.tunnelEndpoint,
        protocol: convertFromTransportProtocol(state.tunnelEndpoint.protocol),
        entryEndpoint:
          state.tunnelEndpoint.entryEndpoint &&
          convertFromEntryEndpoint(state.tunnelEndpoint.entryEndpoint),
      },
      obfuscation,
      location: state.location && {
        ...state.location,
        hostname: state.location.location?.hostname,
        entryHostname: state.location.entryLocation?.hostname,
      },
    };
  }
  return undefined;
}

function convertFromObfuscationMultiplexer(
  multiplexer: grpcTypes.ObfuscationMultiplexer.AsObject,
): IObfuscationEndpoint[] {
  return multiplexer.endpointsList.map((transport) =>
    convertFromObfuscationEndpoint(transport.obfuscationType, transport.endpoint!),
  );
}

function convertFromSelectedObfuscation(
  selected: grpcTypes.ObfuscationEndpoint.AsObject,
): IObfuscationEndpoint[] {
  return [convertFromObfuscationEndpoint(selected.obfuscationType, selected.endpoint!)];
}

function convertFromFeatureIndicators(
  featureIndicators?: Array<grpcTypes.FeatureIndicator>,
): Array<FeatureIndicator> | undefined {
  return featureIndicators
    ?.map(convertFromFeatureIndicator)
    .filter((indicator) => indicator !== undefined);
}

function convertFromFeatureIndicator(
  featureIndicator: grpcTypes.FeatureIndicator,
): FeatureIndicator | undefined {
  switch (featureIndicator) {
    case grpcTypes.FeatureIndicator.QUANTUM_RESISTANCE:
      return FeatureIndicator.quantumResistance;
    // Custom VPN is not supported in the desktop app
    case grpcTypes.FeatureIndicator.CUSTOM_VPN:
      return undefined;
    case grpcTypes.FeatureIndicator.MULTIHOP:
      return FeatureIndicator.multihop;
    case grpcTypes.FeatureIndicator.SPLIT_TUNNELING:
      return FeatureIndicator.splitTunneling;
    case grpcTypes.FeatureIndicator.MULTIHOP_AUTO:
      return FeatureIndicator.multihopAuto;
    case grpcTypes.FeatureIndicator.LOCKDOWN_MODE:
      return FeatureIndicator.lockdownMode;
    case grpcTypes.FeatureIndicator.UDP_2_TCP:
      return FeatureIndicator.udp2tcp;
    case grpcTypes.FeatureIndicator.LAN_SHARING:
      return FeatureIndicator.lanSharing;
    case grpcTypes.FeatureIndicator.DNS_CONTENT_BLOCKERS:
      return FeatureIndicator.dnsContentBlockers;
    case grpcTypes.FeatureIndicator.CUSTOM_DNS:
      return FeatureIndicator.customDns;
    case grpcTypes.FeatureIndicator.SERVER_IP_OVERRIDE:
      return FeatureIndicator.serverIpOverride;
    case grpcTypes.FeatureIndicator.CUSTOM_MTU:
      return FeatureIndicator.customMtu;
    case grpcTypes.FeatureIndicator.DAITA:
      return FeatureIndicator.daita;
    case grpcTypes.FeatureIndicator.SHADOWSOCKS:
      return FeatureIndicator.shadowsocks;
    case grpcTypes.FeatureIndicator.QUIC:
      return FeatureIndicator.quic;
    case grpcTypes.FeatureIndicator.LWO:
      return FeatureIndicator.lwo;
    case grpcTypes.FeatureIndicator.WIREGUARD_PORT:
      return FeatureIndicator.wireGuardPort;
  }
}

function convertFromObfuscationEndpoint(
  obfuscationType: grpcTypes.ObfuscationEndpoint.ObfuscationType,
  obfuscationEndpoint: grpcTypes.Endpoint.AsObject,
): IObfuscationEndpoint {
  let translatedType: EndpointObfuscationType;
  switch (obfuscationType) {
    case grpcTypes.ObfuscationEndpoint.ObfuscationType.UDP2TCP:
      translatedType = 'udp2tcp';
      break;
    case grpcTypes.ObfuscationEndpoint.ObfuscationType.SHADOWSOCKS:
      translatedType = 'shadowsocks';
      break;
    case grpcTypes.ObfuscationEndpoint.ObfuscationType.QUIC:
      translatedType = 'quic';
      break;
    case grpcTypes.ObfuscationEndpoint.ObfuscationType.LWO:
      translatedType = 'lwo';
      break;
    case grpcTypes.ObfuscationEndpoint.ObfuscationType.DIRECT:
      translatedType = 'direct';
      break;
    default:
      throw new Error('unsupported obfuscation protocol');
  }

  return {
    address: obfuscationEndpoint.address,
    protocol: convertFromTransportProtocol(obfuscationEndpoint.protocol),
    obfuscationType: translatedType,
  };
}

function convertFromEntryEndpoint(entryEndpoint: grpcTypes.Endpoint.AsObject) {
  return {
    address: entryEndpoint.address,
    transportProtocol: convertFromTransportProtocol(entryEndpoint.protocol),
  };
}

export function convertFromSettings(settings: grpcTypes.Settings): ISettings | undefined {
  const settingsObject = settings.toObject();
  const relaySettings = convertFromRelaySettings(settings.getRelaySettings())!;
  const tunnelOptions = convertFromTunnelOptions(settingsObject.tunnelOptions!);
  const splitTunnel = settingsObject.splitTunnel ?? { enableExclusions: false, appsList: [] };
  const obfuscationSettings = convertFromObfuscationSettings(settingsObject.obfuscationSettings);
  const customLists = convertFromCustomListSettings(settings.getCustomLists());
  const apiAccessMethods = convertFromApiAccessMethodSettings(settings.getApiAccessMethods()!);
  const relayOverrides = settingsObject.relayOverridesList;
  const recents = convertFromRecents(settings.getRecents());

  return {
    ...settings.toObject(),
    relaySettings,
    tunnelOptions,
    splitTunnel,
    obfuscationSettings,
    customLists,
    apiAccessMethods,
    relayOverrides,
    recents,
  };
}

export function convertFromMigrationEvent(
  splitFilterMigration: grpcTypes.SplitFilterMigration,
): SettingsMigration[] {
  // We need to check `hasScenario` since `getScenario()` will return 0 if the scenario is not set,
  // which is a valid value for the enum.
  const scenario = splitFilterMigration.hasScenario()
    ? splitFilterMigration.getScenario()
    : undefined;

  if (scenario === undefined) {
    return [];
  }
  return [
    {
      type: 'split-filter',
      scenario: convertFromSplitFilterMigrationScenario(scenario),
    },
  ];
}

function convertFromSplitFilterMigrationScenario(
  scenario: grpcTypes.SplitFilterMigration.Scenario,
): SplitFilterMigrationScenario {
  switch (scenario) {
    case grpcTypes.SplitFilterMigration.Scenario.ONEA:
      return 'one-a';
    case grpcTypes.SplitFilterMigration.Scenario.ONEB:
      return 'one-b';
    case grpcTypes.SplitFilterMigration.Scenario.TWO:
      return 'two';
    case grpcTypes.SplitFilterMigration.Scenario.THREEA:
      return 'three-a';
    case grpcTypes.SplitFilterMigration.Scenario.THREEB:
      return 'three-b';
    case grpcTypes.SplitFilterMigration.Scenario.FOURA:
      return 'four-a';
    case grpcTypes.SplitFilterMigration.Scenario.FOURB:
      return 'four-b';
    case grpcTypes.SplitFilterMigration.Scenario.FIVEA:
      return 'five-a';
    case grpcTypes.SplitFilterMigration.Scenario.FIVEB:
      return 'five-b';
    case grpcTypes.SplitFilterMigration.Scenario.SIXA:
      return 'six-a';
    case grpcTypes.SplitFilterMigration.Scenario.SIXB:
      return 'six-b';
    case grpcTypes.SplitFilterMigration.Scenario.SEVENA:
      return 'seven-a';
    case grpcTypes.SplitFilterMigration.Scenario.SEVENB:
      return 'seven-b';
    default:
      return scenario satisfies never;
  }
}

function convertFromRecents(recents: grpcTypes.Recents | undefined): Recents | undefined {
  if (!recents) {
    return undefined;
  }

  const entries = recents
    .getEntriesList()
    .map((entry) => {
      const automatic = entry.getAutomatic();
      if (automatic) {
        return 'automatic';
      }
      return convertFromLocationConstraint(entry.getLocation());
    })
    .filter((location) => location !== undefined);
  const exits = recents
    .getExitsList()
    .map((exit) => convertFromLocationConstraint(exit.getLocation()))
    .filter((location) => location !== undefined);

  return {
    entries,
    exits,
  };
}

function convertFromRelaySettings(
  relaySettings?: grpcTypes.RelaySettings,
): RelaySettings | undefined {
  if (relaySettings) {
    switch (relaySettings.getEndpointCase()) {
      case grpcTypes.RelaySettings.EndpointCase.ENDPOINT_NOT_SET:
        return undefined;
      case grpcTypes.RelaySettings.EndpointCase.CUSTOM: {
        const custom = relaySettings.getCustom()?.toObject();
        const config = relaySettings.getCustom()?.getConfig();
        const connectionConfig = config && convertFromConnectionConfig(config);
        return (
          custom &&
          connectionConfig && {
            customTunnelEndpoint: {
              ...custom,
              config: connectionConfig,
            },
          }
        );
      }
      case grpcTypes.RelaySettings.EndpointCase.NORMAL: {
        const normal = relaySettings.getNormal()!;
        const locationConstraint = convertFromLocationConstraint(normal.getLocation());
        const location = wrapConstraint(locationConstraint);
        const providers = normal.getProvidersList();
        const ownership = convertFromOwnership(normal.getOwnership());
        const wireguardConstraints = convertFromWireguardConstraints(
          normal.getWireguardConstraints()!,
        );

        return {
          normal: {
            location,
            providers,
            ownership,
            wireguardConstraints,
          },
        };
      }
    }
  } else {
    return undefined;
  }
}

function convertFromConnectionConfig(
  connectionConfig: grpcTypes.WireguardConfig,
): ConnectionConfig | undefined {
  const connectionConfigObject = connectionConfig.toObject();
  return (
    connectionConfigObject.tunnel &&
    connectionConfigObject.peer && {
      wireguard: {
        ...connectionConfigObject,
        tunnel: {
          privateKey: convertFromWireguardKey(connectionConfigObject.tunnel.privateKey),
          addresses: connectionConfigObject.tunnel.addressesList,
        },
        peer: {
          ...connectionConfigObject.peer,
          addresses: connectionConfigObject.peer.allowedIpsList,
          publicKey: convertFromWireguardKey(connectionConfigObject.peer.publicKey),
        },
      },
    }
  );
}

function convertFromLocationConstraint(
  location?: grpcTypes.LocationConstraint,
): RelayLocation | undefined {
  if (location === undefined) {
    return undefined;
  } else if (location.getTypeCase() === grpcTypes.LocationConstraint.TypeCase.CUSTOM_LIST) {
    return { customList: location.getCustomList() };
  } else {
    const innerLocation = location.getLocation()?.toObject();
    return innerLocation && convertFromGeographicConstraint(innerLocation);
  }
}

function convertFromGeographicConstraint(
  location: grpcTypes.GeographicLocationConstraint.AsObject,
): RelayLocation {
  if (location.hostname) {
    return location;
  } else if (location.city) {
    return {
      country: location.country,
      city: location.city,
    };
  } else {
    return {
      country: location.country,
    };
  }
}

function convertFromTunnelOptions(tunnelOptions: grpcTypes.TunnelOptions.AsObject): ITunnelOptions {
  return {
    mtu: tunnelOptions.mtu,
    quantumResistant: convertFromQuantumResistantState(tunnelOptions.quantumResistant?.state),
    daita: tunnelOptions.daita?.enabled ?? false,
    enableIpv6: tunnelOptions.enableIpv6,
    dns: {
      state:
        tunnelOptions.dnsOptions?.state === grpcTypes.DnsOptions.DnsState.CUSTOM
          ? 'custom'
          : 'default',
      defaultOptions: {
        blockAds: tunnelOptions.dnsOptions?.defaultOptions?.blockAds ?? false,
        blockTrackers: tunnelOptions.dnsOptions?.defaultOptions?.blockTrackers ?? false,
        blockMalware: tunnelOptions.dnsOptions?.defaultOptions?.blockMalware ?? false,
        blockAdultContent: tunnelOptions.dnsOptions?.defaultOptions?.blockAdultContent ?? false,
        blockGambling: tunnelOptions.dnsOptions?.defaultOptions?.blockGambling ?? false,
        blockSocialMedia: tunnelOptions.dnsOptions?.defaultOptions?.blockSocialMedia ?? false,
      },
      customOptions: {
        addresses: tunnelOptions.dnsOptions?.customOptions?.addressesList ?? [],
      },
    },
  };
}

function convertFromQuantumResistantState(state?: grpcTypes.QuantumResistantState.State): boolean {
  return state === undefined
    ? true // default value
    : {
        [grpcTypes.QuantumResistantState.State.ON]: true,
        [grpcTypes.QuantumResistantState.State.OFF]: false,
      }[state];
}

function convertFromObfuscationSettings(
  obfuscationSettings?: grpcTypes.ObfuscationSettings.AsObject,
): ObfuscationSettings {
  let selectedObfuscationType = ObfuscationType.auto;
  switch (obfuscationSettings?.selectedObfuscation) {
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.OFF:
      selectedObfuscationType = ObfuscationType.off;
      break;
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.UDP2TCP:
      selectedObfuscationType = ObfuscationType.udp2tcp;
      break;
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.SHADOWSOCKS:
      selectedObfuscationType = ObfuscationType.shadowsocks;
      break;
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.QUIC:
      selectedObfuscationType = ObfuscationType.quic;
      break;
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.LWO:
      selectedObfuscationType = ObfuscationType.lwo;
      break;
    case grpcTypes.ObfuscationSettings.SelectedObfuscation.WIREGUARD_PORT:
      selectedObfuscationType = ObfuscationType.wireGuardPort;
      break;
  }

  return {
    selectedObfuscation: selectedObfuscationType,
    udp2tcpSettings: obfuscationSettings?.udp2tcp
      ? { port: convertFromConstraint(obfuscationSettings.udp2tcp.port) }
      : { port: 'any' },
    shadowsocksSettings: obfuscationSettings?.shadowsocks
      ? { port: convertFromConstraint(obfuscationSettings.shadowsocks.port) }
      : { port: 'any' },
    wireGuardPortSettings: obfuscationSettings?.wireguardPort
      ? { port: convertFromConstraint(obfuscationSettings.wireguardPort.port) }
      : { port: 'any' },
    lwoSettings: obfuscationSettings?.lwo
      ? { port: convertFromConstraint(obfuscationSettings.lwo.port) }
      : { port: 'any' },
  };
}

function convertFromAppUpgradeError(error: grpcTypes.AppUpgradeError.Error): DaemonAppUpgradeError {
  switch (error) {
    case grpcTypes.AppUpgradeError.Error.DOWNLOAD_FAILED:
      return 'DOWNLOAD_FAILED';
    case grpcTypes.AppUpgradeError.Error.VERIFICATION_FAILED:
      return 'VERIFICATION_FAILED';
    default:
      return 'GENERAL_ERROR';
  }
}

export function convertFromAppUpgradeEvent(data: grpcTypes.AppUpgradeEvent): DaemonAppUpgradeEvent {
  const downloadStartingData = data.getDownloadStarting();
  if (downloadStartingData !== undefined) {
    return { type: 'APP_UPGRADE_STATUS_DOWNLOAD_STARTED' };
  }

  const downloadProgressData = data.getDownloadProgress();
  if (downloadProgressData !== undefined) {
    const [server, progress, timeLeftDuration] = [
      downloadProgressData.getServer(),
      downloadProgressData.getProgress(),
      downloadProgressData.getTimeLeft(),
    ];

    const timeLeft = timeLeftDuration?.getSeconds();

    return { type: 'APP_UPGRADE_STATUS_DOWNLOAD_PROGRESS', server, progress, timeLeft };
  }

  if (data.hasUpgradeAborted()) {
    return { type: 'APP_UPGRADE_STATUS_ABORTED' };
  }

  if (data.hasVerifyingInstaller()) {
    return { type: 'APP_UPGRADE_STATUS_VERIFYING_INSTALLER' };
  }

  if (data.hasVerifiedInstaller()) {
    return { type: 'APP_UPGRADE_STATUS_VERIFIED_INSTALLER' };
  }

  const errorData = data.getError();
  if (errorData !== undefined) {
    const error = errorData.getError();

    return {
      type: 'APP_UPGRADE_ERROR',
      error: convertFromAppUpgradeError(error),
    };
  }

  // Handle unknown AppUpgradeEvent messages
  const keys = Object.entries(data.toObject())
    .filter(([, value]) => value !== undefined)
    .map(([key]) => key);
  throw new Error(`Unknown app upgrade event received containing ${keys}`);
}

export function convertFromAppVersionInfo(data: grpcTypes.AppVersionInfo): IAppVersionInfo {
  const { suggestedUpgrade, ...appVersionInfo } = data.toObject();
  const changelog = suggestedUpgrade?.changelog ? parseChangelog(suggestedUpgrade?.changelog) : [];

  if (suggestedUpgrade) {
    return {
      ...appVersionInfo,
      suggestedUpgrade: {
        ...suggestedUpgrade,
        changelog,
      },
    };
  }

  return appVersionInfo;
}

export function convertFromDaemonEvent(data: grpcTypes.DaemonEvent): DaemonEvent {
  const tunnelState = data.getTunnelState();
  if (tunnelState !== undefined) {
    return { tunnelState: convertFromTunnelState(tunnelState)! };
  }

  const settings = data.getSettings();
  if (settings !== undefined) {
    return { settings: convertFromSettings(settings)! };
  }

  const relayList = data.getRelayList();
  if (relayList !== undefined) {
    return { relayList: convertFromRelayList(relayList) };
  }

  const deviceConfig = data.getDevice();
  if (deviceConfig !== undefined) {
    return { device: convertFromDeviceEvent(deviceConfig) };
  }

  const deviceRemoval = data.getRemoveDevice();
  if (deviceRemoval !== undefined) {
    return { deviceRemoval: convertFromDeviceRemoval(deviceRemoval) };
  }

  const versionInfo = data.getVersionInfo();
  if (versionInfo !== undefined) {
    return { appVersionInfo: convertFromAppVersionInfo(versionInfo) };
  }

  const newAccessMethod = data.getNewAccessMethod();
  if (newAccessMethod !== undefined) {
    return { accessMethodSetting: convertFromApiAccessMethodSetting(newAccessMethod) };
  }

  // Handle unknown daemon events
  const keys = Object.entries(data.toObject())
    .filter(([, value]) => value !== undefined)
    .map(([key]) => key);
  throw new Error(`Unknown daemon event received containing ${keys}`);
}

function convertFromOwnership(ownership: grpcTypes.Ownership): Ownership {
  switch (ownership) {
    case grpcTypes.Ownership.ANY:
      return Ownership.any;
    case grpcTypes.Ownership.MULLVAD_OWNED:
      return Ownership.mullvadOwned;
    case grpcTypes.Ownership.RENTED:
      return Ownership.rented;
  }
}

export function convertToOwnership(ownership: Ownership): grpcTypes.Ownership {
  switch (ownership) {
    case Ownership.any:
      return grpcTypes.Ownership.ANY;
    case Ownership.mullvadOwned:
      return grpcTypes.Ownership.MULLVAD_OWNED;
    case Ownership.rented:
      return grpcTypes.Ownership.RENTED;
  }
}

function convertFromMultihop(multihop: grpcTypes.WireguardConstraints.Multihop): MultihopMode {
  switch (multihop) {
    case grpcTypes.WireguardConstraints.Multihop.ALWAYS:
      return 'always';
    case grpcTypes.WireguardConstraints.Multihop.NEVER:
      return 'never';
    case grpcTypes.WireguardConstraints.Multihop.AUTO:
      return 'when-needed';
    default:
      return multihop satisfies never;
  }
}

function convertToMultihop(multihop: MultihopMode): grpcTypes.WireguardConstraints.Multihop {
  switch (multihop) {
    case 'always':
      return grpcTypes.WireguardConstraints.Multihop.ALWAYS;
    case 'never':
      return grpcTypes.WireguardConstraints.Multihop.NEVER;
    case 'when-needed':
      return grpcTypes.WireguardConstraints.Multihop.AUTO;
    default:
      return multihop satisfies never;
  }
}

function convertFromWireguardConstraints(
  constraints: grpcTypes.WireguardConstraints,
): IWireguardConstraints {
  const multihop = convertFromMultihop(constraints.getMultihop());

  const result: IWireguardConstraints = {
    multihop,
    ipVersion: 'any',
    entryLocation: 'any',
    entryOwnership: Ownership.any,
    entryProviders: [],
  };

  // `getIpVersion()` is not falsy if type is 'any'
  if (constraints.hasIpVersion()) {
    switch (constraints.getIpVersion()) {
      case grpcTypes.IpVersion.V4:
        result.ipVersion = { only: 'ipv4' };
        break;
      case grpcTypes.IpVersion.V6:
        result.ipVersion = { only: 'ipv6' };
        break;
    }
  }

  const entryLocation = constraints.getEntryLocation();
  if (entryLocation) {
    const location = convertFromLocationConstraint(entryLocation);
    result.entryLocation = wrapConstraint(location);
  }

  const entryProviders = constraints.getEntryProvidersList();
  if (entryProviders) {
    result.entryProviders = entryProviders;
  }

  const entryOwnership = constraints.getEntryOwnership();
  if (entryOwnership) {
    result.entryOwnership = convertFromOwnership(entryOwnership);
  }

  return result;
}

function convertFromConstraint<T>(value: T | undefined): Constraint<T> {
  if (value) {
    return { only: value };
  } else {
    return 'any';
  }
}

export function convertToDaitaSettings(enabled: boolean) {
  const grpcDaitaSettings = new grpcTypes.DaitaSettings();
  grpcDaitaSettings.setEnabled(enabled);

  return grpcDaitaSettings;
}

export function convertToAntiCensorshipSettings(obfuscationSettings: ObfuscationSettings) {
  const grpcObfuscationSettings = new grpcTypes.ObfuscationSettings();
  switch (obfuscationSettings.selectedObfuscation) {
    case ObfuscationType.auto:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.AUTO,
      );
      break;
    case ObfuscationType.off:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.OFF,
      );
      break;
    case ObfuscationType.shadowsocks:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.SHADOWSOCKS,
      );
      break;
    case ObfuscationType.udp2tcp:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.UDP2TCP,
      );
      break;
    case ObfuscationType.quic:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.QUIC,
      );
      break;
    case ObfuscationType.lwo:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.LWO,
      );
      break;
    case ObfuscationType.wireGuardPort:
      grpcObfuscationSettings.setSelectedObfuscation(
        grpcTypes.ObfuscationSettings.SelectedObfuscation.WIREGUARD_PORT,
      );
      break;
  }

  if (obfuscationSettings.udp2tcpSettings) {
    const grpcUdp2tcpSettings = new grpcTypes.ObfuscationSettings.Udp2TcpObfuscation();
    if (obfuscationSettings.udp2tcpSettings.port !== 'any') {
      grpcUdp2tcpSettings.setPort(obfuscationSettings.udp2tcpSettings.port.only);
    }
    grpcObfuscationSettings.setUdp2tcp(grpcUdp2tcpSettings);
  }

  if (obfuscationSettings.shadowsocksSettings) {
    const shadowsocksSettings = new grpcTypes.ObfuscationSettings.Shadowsocks();
    if (obfuscationSettings.shadowsocksSettings.port !== 'any') {
      shadowsocksSettings.setPort(obfuscationSettings.shadowsocksSettings.port.only);
    }
    grpcObfuscationSettings.setShadowsocks(shadowsocksSettings);
  }

  if (obfuscationSettings.wireGuardPortSettings) {
    const wireGuardPortSettings = new grpcTypes.ObfuscationSettings.WireguardPort();
    if (obfuscationSettings.wireGuardPortSettings.port !== 'any') {
      wireGuardPortSettings.setPort(obfuscationSettings.wireGuardPortSettings.port.only);
    }
    grpcObfuscationSettings.setWireguardPort(wireGuardPortSettings);
  }

  if (obfuscationSettings.lwoSettings) {
    const lwoSettings = new grpcTypes.ObfuscationSettings.Lwo();
    if (obfuscationSettings.lwoSettings.port !== 'any') {
      lwoSettings.setPort(obfuscationSettings.lwoSettings.port.only);
    }
    grpcObfuscationSettings.setLwo(lwoSettings);
  }

  return grpcObfuscationSettings;
}

export function convertToRelayConstraints(
  constraints: IRelaySettingsNormal,
): grpcTypes.NormalRelaySettings {
  const relayConstraints = new grpcTypes.NormalRelaySettings();

  relayConstraints.setLocation(convertToLocation(unwrapConstraint(constraints.location)));
  relayConstraints.setWireguardConstraints(
    convertToWireguardConstraints(constraints.wireguardConstraints),
  );
  relayConstraints.setProvidersList(constraints.providers);
  relayConstraints.setOwnership(convertToOwnership(constraints.ownership));

  return relayConstraints;
}

export function convertToLocation(
  constraint: RelayLocation | undefined,
): grpcTypes.LocationConstraint | undefined {
  const locationConstraint = new grpcTypes.LocationConstraint();
  if (constraint && 'customList' in constraint && constraint.customList) {
    locationConstraint.setCustomList(constraint.customList);
  } else {
    const location = constraint && convertToGeographicConstraint(constraint);
    locationConstraint.setLocation(location);
  }

  return locationConstraint;
}

function convertToGeographicConstraint(
  location: RelayLocation,
): grpcTypes.GeographicLocationConstraint {
  const relayLocation = new grpcTypes.GeographicLocationConstraint();
  if ('hostname' in location) {
    relayLocation.setCountry(location.country);
    relayLocation.setCity(location.city);
    relayLocation.setHostname(location.hostname);
  } else if ('city' in location) {
    relayLocation.setCountry(location.country);
    relayLocation.setCity(location.city);
  } else if ('country' in location) {
    relayLocation.setCountry(location.country);
  }

  return relayLocation;
}

export function convertToIpVersion(ipVersion: IpVersion): grpcTypes.IpVersion {
  switch (ipVersion) {
    case 'ipv4':
      return grpcTypes.IpVersion.V4;
    case 'ipv6':
      return grpcTypes.IpVersion.V6;
    default:
      return ipVersion satisfies never;
  }
}

function convertToWireguardConstraints(
  constraint: Partial<IWireguardConstraints> | undefined,
): grpcTypes.WireguardConstraints | undefined {
  if (constraint) {
    const wireguardConstraints = new grpcTypes.WireguardConstraints();

    const ipVersion = unwrapConstraint(constraint.ipVersion);
    if (ipVersion) {
      const ipVersionProtocol = convertToIpVersion(ipVersion);
      wireguardConstraints.setIpVersion(ipVersionProtocol);
    }

    if (constraint.multihop !== undefined) {
      wireguardConstraints.setMultihop(convertToMultihop(constraint.multihop));
    }

    if (constraint.entryProviders) {
      wireguardConstraints.setEntryProvidersList(constraint.entryProviders);
    }

    if (constraint.entryOwnership) {
      wireguardConstraints.setEntryOwnership(convertToOwnership(constraint.entryOwnership));
    }

    const entryLocation = unwrapConstraint(constraint.entryLocation);
    if (entryLocation) {
      const entryLocationConstraint = convertToLocation(entryLocation);
      wireguardConstraints.setEntryLocation(entryLocationConstraint);
    }

    return wireguardConstraints;
  }
  return undefined;
}

function convertToTransportProtocol(protocol: RelayProtocol): grpcTypes.TransportProtocol {
  switch (protocol) {
    case 'udp':
      return grpcTypes.TransportProtocol.UDP;
    case 'tcp':
      return grpcTypes.TransportProtocol.TCP;
  }
}

function convertFromDeviceEvent(deviceEvent: grpcTypes.DeviceEvent): DeviceEvent {
  const deviceState = convertFromDeviceState(deviceEvent.getNewState()!);
  switch (deviceEvent.getCause()) {
    case grpcTypes.DeviceEvent.Cause.LOGGED_IN:
      return { type: 'logged in', deviceState: deviceState as LoggedInDeviceState };
    case grpcTypes.DeviceEvent.Cause.LOGGED_OUT:
      return { type: 'logged out', deviceState: deviceState as LoggedOutDeviceState };
    case grpcTypes.DeviceEvent.Cause.REVOKED:
      return { type: 'revoked', deviceState: deviceState as LoggedOutDeviceState };
    case grpcTypes.DeviceEvent.Cause.UPDATED:
      return { type: 'updated', deviceState: deviceState as LoggedInDeviceState };
    case grpcTypes.DeviceEvent.Cause.ROTATED_KEY:
      return { type: 'rotated_key', deviceState: deviceState as LoggedInDeviceState };
  }
}

export function convertFromDeviceState(deviceState: grpcTypes.DeviceState): DeviceState {
  switch (deviceState.getState()) {
    case grpcTypes.DeviceState.State.LOGGED_IN: {
      const accountAndDevice = deviceState.getDevice()!;
      const device = accountAndDevice.getDevice();
      return {
        type: 'logged in',
        accountAndDevice: {
          accountNumber: accountAndDevice.getAccountNumber(),
          device: device && convertFromDevice(device),
        },
      };
    }
    case grpcTypes.DeviceState.State.LOGGED_OUT:
      return { type: 'logged out' };
    case grpcTypes.DeviceState.State.REVOKED:
      return { type: 'revoked' };
  }
}

function convertFromDeviceRemoval(deviceRemoval: grpcTypes.RemoveDeviceEvent): Array<IDevice> {
  return deviceRemoval.getNewDeviceListList().map(convertFromDevice);
}

export function convertFromDevice(device: grpcTypes.Device): IDevice {
  const created = ensureExists(device.getCreated(), "no 'created' field for device").toDate();
  const asObject = device.toObject();

  return {
    ...asObject,
    created: created,
  };
}

function convertFromCustomListSettings(
  customListSettings?: grpcTypes.CustomListSettings,
): CustomLists {
  return customListSettings ? convertFromCustomLists(customListSettings.getCustomListsList()) : [];
}

function convertFromCustomLists(customLists: Array<grpcTypes.CustomList>): CustomLists {
  return customLists.map((list) => ({
    id: list.getId(),
    name: list.getName(),
    locations: list
      .getLocationsList()
      .map((location) =>
        convertFromGeographicConstraint(location.toObject()),
      ) as Array<RelayLocationGeographical>,
  }));
}

export function convertToCustomList(customList: ICustomList): grpcTypes.CustomList {
  const grpcCustomList = new grpcTypes.CustomList();
  grpcCustomList.setId(customList.id);
  grpcCustomList.setName(customList.name);

  const locations = customList.locations.map(convertToGeographicConstraint);
  grpcCustomList.setLocationsList(locations);

  return grpcCustomList;
}

export function convertToApiAccessMethodSetting(
  method: AccessMethodSetting,
): grpcTypes.AccessMethodSetting {
  const updatedMethod = new grpcTypes.AccessMethodSetting();
  const uuid = new grpcTypes.UUID();
  uuid.setValue(method.id);
  updatedMethod.setId(uuid);
  return fillApiAccessMethodSetting(updatedMethod, method);
}

export function convertToNewApiAccessMethodSetting(
  method: NewAccessMethodSetting,
): grpcTypes.NewAccessMethodSetting {
  const newMethod = new grpcTypes.NewAccessMethodSetting();
  return fillApiAccessMethodSetting(newMethod, method);
}

function fillApiAccessMethodSetting<T extends grpcTypes.NewAccessMethodSetting>(
  newMethod: T,
  method: NewAccessMethodSetting,
): T {
  newMethod.setName(method.name);
  newMethod.setEnabled(method.enabled);

  const accessMethod = new grpcTypes.AccessMethod();
  switch (method.type) {
    case 'direct': {
      const direct = new grpcTypes.AccessMethod.Direct();
      accessMethod.setDirect(direct);
      break;
    }
    case 'bridges': {
      const bridges = new grpcTypes.AccessMethod.Bridges();
      accessMethod.setBridges(bridges);
      break;
    }
    case 'encrypted-dns-proxy': {
      const encryptedDnsProxy = new grpcTypes.AccessMethod.EncryptedDnsProxy();
      accessMethod.setEncryptedDnsProxy(encryptedDnsProxy);
      break;
    }
    case 'domain-fronting': {
      const domainFronting = new grpcTypes.AccessMethod.DomainFronting();
      accessMethod.setDomainFronting(domainFronting);
      break;
    }
    default:
      accessMethod.setCustom(convertToCustomProxy(method));
  }

  newMethod.setAccessMethod(accessMethod);
  return newMethod;
}

export function convertToCustomProxy(proxy: CustomProxy): grpcTypes.CustomProxy {
  const customProxy = new grpcTypes.CustomProxy();

  switch (proxy.type) {
    case 'socks5-local': {
      const socks5Local = new grpcTypes.Socks5Local();
      socks5Local.setRemoteIp(proxy.remoteIp);
      socks5Local.setRemotePort(proxy.remotePort);
      socks5Local.setRemoteTransportProtocol(
        convertToTransportProtocol(proxy.remoteTransportProtocol),
      );
      socks5Local.setLocalPort(proxy.localPort);
      customProxy.setSocks5local(socks5Local);
      break;
    }
    case 'socks5-remote': {
      const socks5Remote = new grpcTypes.Socks5Remote();
      socks5Remote.setIp(proxy.ip);
      socks5Remote.setPort(proxy.port);
      if (proxy.authentication !== undefined) {
        socks5Remote.setAuth(convertToSocksAuth(proxy.authentication));
      }
      customProxy.setSocks5remote(socks5Remote);
      break;
    }
    case 'shadowsocks': {
      const shadowsocks = new grpcTypes.Shadowsocks();
      shadowsocks.setIp(proxy.ip);
      shadowsocks.setPort(proxy.port);
      shadowsocks.setPassword(proxy.password);
      shadowsocks.setCipher(convertToGrpcShadowsocksCipher(proxy.cipher));
      customProxy.setShadowsocks(shadowsocks);
      break;
    }
  }

  return customProxy;
}

export function convertFromGrpcShadowsocksCiphers(
  ciphers: grpcTypes.Shadowsocks.Cipher[],
): ShadowsocksCipher[] {
  return ciphers.map((cipher) => {
    const name = cipher.getName();
    return {
      name,
    };
  });
}

export function convertFromGrpcShadowsocksCipher(
  cipher: grpcTypes.Shadowsocks.Cipher,
): ShadowsocksCipher {
  return {
    name: cipher.getName(),
  };
}

export function convertToGrpcShadowsocksCipher(
  cipher: ShadowsocksCipher,
): grpcTypes.Shadowsocks.Cipher {
  const grpcCipher = new grpcTypes.Shadowsocks.Cipher();
  grpcCipher.setName(cipher.name);
  return grpcCipher;
}

function convertToSocksAuth(authentication: SocksAuth): grpcTypes.SocksAuth {
  const auth = new grpcTypes.SocksAuth();
  auth.setUsername(authentication.username);
  auth.setPassword(authentication.password);
  return auth;
}

function convertFromApiAccessMethodSettings(
  accessMethods: grpcTypes.ApiAccessMethodSettings,
): ApiAccessMethodSettings {
  const direct = convertFromApiAccessMethodSetting(
    ensureExists(accessMethods.getDirect(), "no 'Direct' access method was found"),
  ) as AccessMethodSetting<DirectMethod>;
  const bridges = convertFromApiAccessMethodSetting(
    ensureExists(accessMethods.getMullvadBridges(), "no 'Mullvad Bridges' access method was found"),
  ) as AccessMethodSetting<BridgesMethod>;
  const encryptedDnsProxy = convertFromApiAccessMethodSetting(
    ensureExists(
      accessMethods.getEncryptedDnsProxy(),
      "no 'Encrypted DNS proxy' access method was found",
    ),
  ) as AccessMethodSetting<EncryptedDnsProxy>;
  const domainFronting = convertFromApiAccessMethodSetting(
    ensureExists(accessMethods.getDomainFronting(), "no 'Domain fronting' access method was found"),
  ) as AccessMethodSetting<DomainFronting>;
  const custom = accessMethods
    .getCustomList()
    .filter((setting) => setting.hasId() && setting.hasAccessMethod())
    .map(convertFromApiAccessMethodSetting)
    // The last filter helps TypeScript infer the custom proxy type.
    .filter(isCustomProxy);

  return {
    direct,
    mullvadBridges: bridges,
    encryptedDnsProxy,
    domainFronting,
    custom,
  };
}

function isCustomProxy(
  accessMethod: AccessMethodSetting,
): accessMethod is AccessMethodSetting<CustomProxy> {
  return (
    accessMethod.type !== 'direct' &&
    accessMethod.type !== 'bridges' &&
    accessMethod.type !== 'encrypted-dns-proxy'
  );
}

export function convertFromApiAccessMethodSetting(
  setting: grpcTypes.AccessMethodSetting,
): AccessMethodSetting {
  const id = setting.getId()!;
  const accessMethod = setting.getAccessMethod()!;

  return {
    id: id.getValue(),
    name: setting.getName(),
    enabled: setting.getEnabled(),
    ...convertFromAccessMethod(accessMethod),
  };
}

function convertFromAccessMethod(method: grpcTypes.AccessMethod): AccessMethod {
  switch (method.getAccessMethodCase()) {
    case grpcTypes.AccessMethod.AccessMethodCase.DIRECT:
      return { type: 'direct' };
    case grpcTypes.AccessMethod.AccessMethodCase.BRIDGES:
      return { type: 'bridges' };
    case grpcTypes.AccessMethod.AccessMethodCase.ENCRYPTED_DNS_PROXY:
      return { type: 'encrypted-dns-proxy' };
    case grpcTypes.AccessMethod.AccessMethodCase.DOMAIN_FRONTING:
      return { type: 'domain-fronting' };
    case grpcTypes.AccessMethod.AccessMethodCase.CUSTOM: {
      return convertFromCustomProxy(method.getCustom()!);
    }
    case grpcTypes.AccessMethod.AccessMethodCase.ACCESS_METHOD_NOT_SET:
      throw new Error('Access method not set, which should always be set');
  }
}

function convertFromCustomProxy(proxy: grpcTypes.CustomProxy): CustomProxy {
  switch (proxy.getProxyMethodCase()) {
    case grpcTypes.CustomProxy.ProxyMethodCase.SOCKS5LOCAL: {
      const socks5Local = proxy.getSocks5local()!;
      return {
        type: 'socks5-local',
        remoteIp: socks5Local.getRemoteIp(),
        remotePort: socks5Local.getRemotePort(),
        remoteTransportProtocol: convertFromTransportProtocol(
          socks5Local.getRemoteTransportProtocol(),
        ),
        localPort: socks5Local.getLocalPort(),
      };
    }
    case grpcTypes.CustomProxy.ProxyMethodCase.SOCKS5REMOTE: {
      const socks5Remote = proxy.getSocks5remote()!;
      const auth = socks5Remote.getAuth();
      return {
        type: 'socks5-remote',
        ip: socks5Remote.getIp(),
        port: socks5Remote.getPort(),
        authentication: auth === undefined ? undefined : convertFromSocksAuth(auth),
      };
    }
    case grpcTypes.CustomProxy.ProxyMethodCase.SHADOWSOCKS: {
      const shadowsocks = proxy.getShadowsocks()!;
      return {
        type: 'shadowsocks',
        ip: shadowsocks.getIp(),
        port: shadowsocks.getPort(),
        password: shadowsocks.getPassword(),
        cipher: convertFromGrpcShadowsocksCipher(shadowsocks.getCipher()!),
      };
    }
    case grpcTypes.CustomProxy.ProxyMethodCase.PROXY_METHOD_NOT_SET:
      throw new Error('Custom method not set, which should always be set');
  }
}

function convertFromSocksAuth(auth: grpcTypes.SocksAuth): SocksAuth {
  return {
    username: auth.getUsername(),
    password: auth.getPassword(),
  };
}

export function convertToNewCustomList(customList: NewCustomList): grpcTypes.NewCustomList {
  const newCustomList = new grpcTypes.NewCustomList();
  newCustomList.setName(customList.name);
  const locations = customList.locations.map(convertToGeographicConstraint);
  newCustomList.setLocationsList(locations);
  return newCustomList;
}

export function ensureExists<T>(value: T | undefined, errorMessage: string): T {
  if (value) {
    return value;
  }
  throw new ResponseParseError(errorMessage);
}
