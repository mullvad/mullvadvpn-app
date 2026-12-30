import { IChangelog } from './ipc-types';

export type DisconnectSource =
  | 'gui-disconnect-button'
  | 'gui-expired-account'
  | 'gui-login-unblock'
  | 'gui-device-revoked'
  | 'gui-quit-button'
  | 'tray-disconnect'
  | 'tray-disconnect-quit';

export type LogoutSource = 'gui-logout-button' | 'gui-device-revoked';

export interface IAccountData {
  expiry: string;
}

export type AccountDataError = {
  type: 'error';
  error:
    | 'invalid-account'
    | 'too-many-devices'
    | 'too-many-requests'
    | 'list-devices'
    | 'communication';
};

export type AccountDataResponse = ({ type: 'success' } & IAccountData) | AccountDataError;

export type AccountNumber = string;
export type Ip = string;
export interface ILocation {
  ipv4?: string;
  ipv6?: string;
  country: string;
  city?: string;
  latitude: number;
  longitude: number;
  mullvadExitIp: boolean;
  hostname?: string;
  entryHostname?: string;
  provider?: string;
}

export enum FirewallPolicyErrorType {
  generic,
  locked,
}

export type FirewallPolicyError =
  | { type: FirewallPolicyErrorType.generic }
  | {
      type: FirewallPolicyErrorType.locked;
      name: string;
      pid: number;
    };

export enum ErrorStateCause {
  authFailed,
  ipv6Unavailable,
  setFirewallPolicyError,
  setDnsError,
  startTunnelError,
  createTunnelDeviceError,
  tunnelParameterError,
  isOffline,
  splitTunnelError,
  needFullDiskPermissions,
}

export enum AuthFailedError {
  unknown,
  invalidAccount,
  expiredAccount,
  tooManyConnections,
}

export enum TunnelParameterError {
  noMatchingRelay,
  noMatchingBridgeRelay,
  customTunnelHostResolutionError,
  ipv4Unavailable,
  ipv6Unavailable,
}

export type ErrorStateDetails =
  | {
      cause:
        | ErrorStateCause.ipv6Unavailable
        | ErrorStateCause.setDnsError
        | ErrorStateCause.startTunnelError
        | ErrorStateCause.isOffline
        | ErrorStateCause.splitTunnelError
        | ErrorStateCause.needFullDiskPermissions;
      blockingError?: FirewallPolicyError;
    }
  | {
      cause: ErrorStateCause.authFailed;
      blockingError?: FirewallPolicyError;
      authFailedError: AuthFailedError;
    }
  | {
      cause: ErrorStateCause.createTunnelDeviceError;
      blockingError?: FirewallPolicyError;
      osError?: number;
    }
  | {
      cause: ErrorStateCause.tunnelParameterError;
      blockingError?: FirewallPolicyError;
      parameterError: TunnelParameterError;
    }
  | {
      cause: ErrorStateCause.setFirewallPolicyError;
      blockingError?: FirewallPolicyError;
      policyError: FirewallPolicyError;
    };

export type AfterDisconnect = 'nothing' | 'block' | 'reconnect';

export type RelayProtocol = 'tcp' | 'udp';
export type EndpointObfuscationType = 'udp2tcp' | 'shadowsocks' | 'quic' | 'lwo' | 'direct';

export type Constraint<T> = 'any' | { only: T };
export type LiftedConstraint<T> = 'any' | T;

export function liftConstraint<T>(constraint: Constraint<T>): LiftedConstraint<T> {
  return constraint === 'any' ? constraint : constraint.only;
}
export function wrapConstraint<T>(
  constraint: LiftedConstraint<T> | undefined | null,
): Constraint<T> {
  if (constraint) {
    return constraint === 'any' ? 'any' : { only: constraint };
  }
  return 'any';
}

export type ProxyType = 'shadowsocks' | 'custom';

export enum Ownership {
  any,
  mullvadOwned,
  rented,
}

export interface ITunnelEndpoint {
  address: string;
  protocol: RelayProtocol;
  quantumResistant: boolean;
  entryEndpoint?: IEndpoint;
  daita: boolean;
}

export interface IEndpoint {
  address: string;
  transportProtocol: RelayProtocol;
}

export interface IObfuscationEndpoint {
  address: string;
  protocol: RelayProtocol;
  obfuscationType: EndpointObfuscationType;
}

export interface IProxyEndpoint {
  address: string;
  protocol: RelayProtocol;
  proxyType: ProxyType;
}

export type DaemonEvent =
  | { tunnelState: TunnelState }
  | { settings: ISettings }
  | { relayList: IRelayListWithEndpointData }
  | { appVersionInfo: IAppVersionInfo }
  | { device: DeviceEvent }
  | { deviceRemoval: Array<IDevice> }
  | { accessMethodSetting: AccessMethodSetting };

export type DaemonAppUpgradeEventStatusDownloadStarted = {
  type: 'APP_UPGRADE_STATUS_DOWNLOAD_STARTED';
};

export type DaemonAppUpgradeEventStatusDownloadProgress = {
  type: 'APP_UPGRADE_STATUS_DOWNLOAD_PROGRESS';
  progress: number;
  server: string;
  timeLeft?: number;
};

export type DaemonAppUpgradeEventStatusAborted = {
  type: 'APP_UPGRADE_STATUS_ABORTED';
};

export type DaemonAppUpgradeEventStatusVerifyingInstaller = {
  type: 'APP_UPGRADE_STATUS_VERIFYING_INSTALLER';
};

export type DaemonAppUpgradeEventStatusVerifiedInstaller = {
  type: 'APP_UPGRADE_STATUS_VERIFIED_INSTALLER';
};

export type DaemonAppUpgradeError = 'DOWNLOAD_FAILED' | 'GENERAL_ERROR' | 'VERIFICATION_FAILED';

export type DaemonAppUpgradeEventError = {
  type: 'APP_UPGRADE_ERROR';
  error: DaemonAppUpgradeError;
};

export type DaemonAppUpgradeEventStatus =
  | DaemonAppUpgradeEventStatusDownloadStarted
  | DaemonAppUpgradeEventStatusDownloadProgress
  | DaemonAppUpgradeEventStatusAborted
  | DaemonAppUpgradeEventStatusVerifyingInstaller
  | DaemonAppUpgradeEventStatusVerifiedInstaller;

export type DaemonAppUpgradeEvent = DaemonAppUpgradeEventStatus | DaemonAppUpgradeEventError;

export interface ITunnelStateRelayInfo {
  endpoint: ITunnelEndpoint;
  obfuscation: IObfuscationEndpoint[];
  location?: ILocation;
}

// The order of the variants match the priority order and can be sorted on.
export enum FeatureIndicator {
  daita,
  quantumResistance,
  multihop,
  multihopAuto,
  splitTunneling,
  lockdownMode,
  udp2tcp,
  shadowsocks,
  quic,
  lwo,
  wireGuardPort,
  lanSharing,
  dnsContentBlockers,
  customDns,
  serverIpOverride,
  customMtu,
}

export type DisconnectedState = {
  state: 'disconnected';
  location?: Partial<ILocation>;
  lockedDown: boolean;
};
export type ConnectingState = {
  state: 'connecting';
  details?: ITunnelStateRelayInfo;
  featureIndicators?: Array<FeatureIndicator>;
};
export type ConnectedState = {
  state: 'connected';
  details: ITunnelStateRelayInfo;
  featureIndicators?: Array<FeatureIndicator>;
};
export type DisconnectingState = {
  state: 'disconnecting';
  details: AfterDisconnect;
  location?: Partial<ILocation>;
};
export type ErrorState = { state: 'error'; details: ErrorStateDetails };

export type TunnelState =
  | DisconnectedState
  | ConnectingState
  | ConnectedState
  | DisconnectingState
  | ErrorState;

export interface RelayLocationCountry extends Partial<RelayLocationCustomList> {
  country: string;
}

export interface RelayLocationCity extends RelayLocationCountry {
  city: string;
}

export interface RelayLocationRelay extends RelayLocationCity {
  hostname: string;
}

export interface RelayLocationCustomList {
  customList: string;
}

export type RelayLocationGeographical =
  | RelayLocationRelay
  | RelayLocationCountry
  | RelayLocationCity;

export type RelayLocation = RelayLocationGeographical | RelayLocationCustomList;

export type MultihopMode = 'when-needed' | 'always' | 'never';

export interface IWireguardConstraints {
  ipVersion: Constraint<IpVersion>;
  multihop: MultihopMode;
  entryLocation: Constraint<RelayLocation>;
  entryProviders: string[];
  entryOwnership: Ownership;
}

export type IpVersion = 'ipv4' | 'ipv6';

export interface IRelaySettingsNormal {
  location: Constraint<RelayLocation>;
  providers: string[];
  ownership: Ownership;
  wireguardConstraints: IWireguardConstraints;
}

export type ConnectionConfig = {
  wireguard: {
    tunnel: {
      privateKey: string;
      addresses: string[];
    };
    peer: {
      publicKey: string;
      addresses: string[];
      endpoint: string;
    };
    ipv4Gateway: string;
    ipv6Gateway?: string;
  };
};

// types describing the structure of RelaySettings
export interface IRelaySettingsCustom {
  host: string;
  config: ConnectionConfig;
}
export type RelaySettings =
  | {
      normal: IRelaySettingsNormal;
    }
  | {
      customTunnelEndpoint: IRelaySettingsCustom;
    };

export interface IRelayListWithEndpointData {
  relayList: IRelayList;
  wireguardEndpointData: IWireguardEndpointData;
}

export interface IRelayList {
  countries: IRelayListCountry[];
}

export interface IWireguardEndpointData {
  portRanges: [number, number][];
  udp2tcpPorts: number[];
}

export interface IRelayListCountry {
  name: string;
  code: string;
  cities: IRelayListCity[];
}

export interface IRelayListCity {
  name: string;
  code: string;
  latitude: number;
  longitude: number;
  relays: IRelayListHostname[];
}

export interface IRelayListHostname {
  hostname: string;
  provider: string;
  ipv4AddrIn: string;
  ipv6AddrIn?: string;
  includeInCountry: boolean;
  active: boolean;
  weight: number;
  owned: boolean;
  daita: boolean;
  // The absence of this value signals that the relay does not deploy QUIC.
  quic?: Quic;
  lwo: boolean;
}

export type Quic = {
  domain: string;
  token: string;
  addrIn: string[];
};

export interface ITunnelOptions {
  mtu?: number;
  quantumResistant: boolean;
  daita: boolean;
  enableIpv6: boolean;
  dns: IDnsOptions;
}

export interface IDnsOptions {
  state: 'custom' | 'default';
  customOptions: {
    addresses: string[];
  };
  defaultOptions: {
    blockAds: boolean;
    blockTrackers: boolean;
    blockMalware: boolean;
    blockAdultContent: boolean;
    blockGambling: boolean;
    blockSocialMedia: boolean;
  };
}

export type AppVersionInfoSuggestedUpgrade = {
  changelog: IChangelog;
  verifiedInstallerPath?: string;
  version: string;
};

export interface IAppVersionInfo {
  supported: boolean;
  suggestedUpgrade?: AppVersionInfoSuggestedUpgrade;
  suggestedIsBeta?: boolean;
}

export interface IAccountAndDevice {
  accountNumber: AccountNumber;
  device?: IDevice;
}

export type LoggedInDeviceState = { type: 'logged in'; accountAndDevice: IAccountAndDevice };
export type LoggedOutDeviceState = { type: 'logged out' | 'revoked' };

export type DeviceState = LoggedInDeviceState | LoggedOutDeviceState;

export type DeviceEvent =
  | { type: 'logged in' | 'updated' | 'rotated_key'; deviceState: LoggedInDeviceState }
  | { type: 'logged out' | 'revoked'; deviceState: LoggedOutDeviceState };

export interface IDevice {
  id: string;
  name: string;
  created: Date;
}

export interface IDeviceRemoval {
  accountNumber: string;
  deviceId: string;
}

export type CustomLists = Array<ICustomList>;

// Extend with new event types as needed.
export type SettingsMigration = SplitFilterMigrationEvent;

export const settingsMigrationTypes = ['split-filter'] as const;

export type SettingsMigrationType = (typeof settingsMigrationTypes)[number];

export const splitFilterMigrationScenarios = [
  'one-a',
  'one-b',
  'two',
  'three-a',
  'three-b',
  'four-a',
  'four-b',
  'five-a',
  'five-b',
  'six-a',
  'six-b',
  'seven-a',
  'seven-b',
] as const;

export type SplitFilterMigrationScenario = (typeof splitFilterMigrationScenarios)[number];

export type SplitFilterMigrationEvent = {
  type: Extract<SettingsMigrationType, 'split-filter'>;
  scenario: SplitFilterMigrationScenario;
};

export type RecentEntry = 'automatic' | RelayLocation;
export type RecentExit = RelayLocation;

export type Recents = {
  entries: RecentEntry[];
  exits: RecentExit[];
};

export type ShadowsocksCipher = {
  name: string;
};

export interface ICustomList {
  id: string;
  name: string;
  locations: Array<RelayLocationGeographical>;
}

export type NewCustomList = Pick<ICustomList, 'name' | 'locations'>;

export type CustomListError = { type: 'name already exists' };

export type AccessMethodExistsError = { type: 'name already exists' };

export interface ISettings {
  allowLan: boolean;
  autoConnect: boolean;
  lockdownMode: boolean;
  showBetaReleases: boolean;
  relaySettings: RelaySettings;
  tunnelOptions: ITunnelOptions;
  splitTunnel: SplitTunnelSettings;
  obfuscationSettings: ObfuscationSettings;
  customLists: CustomLists;
  recents?: Recents;
  apiAccessMethods: ApiAccessMethodSettings;
  relayOverrides: Array<RelayOverride>;
}

export type SplitTunnelSettings = {
  enableExclusions: boolean;
  appsList: string[];
};

export type WireGuardPortObfuscationSettings = {
  port: Constraint<number>;
};

export type LwoSettings = {
  port: Constraint<number>;
};

export type Udp2TcpObfuscationSettings = {
  port: Constraint<number>;
};

export type ShadowsocksSettings = {
  port: Constraint<number>;
};

export enum ObfuscationType {
  auto,
  off,
  udp2tcp,
  shadowsocks,
  quic,
  lwo,
  wireGuardPort,
}

export type ObfuscationSettings = {
  selectedObfuscation: ObfuscationType;
  udp2tcpSettings: Udp2TcpObfuscationSettings;
  shadowsocksSettings: ShadowsocksSettings;
  wireGuardPortSettings: WireGuardPortObfuscationSettings;
  lwoSettings: LwoSettings;
};

export interface ISocketAddress {
  host: string;
  port: number;
}

export type VoucherResponse =
  | { type: 'success'; newExpiry: string; secondsAdded: number }
  | { type: 'invalid' | 'already_used' | 'error' };

export interface SocksAuth {
  username: string;
  password: string;
}

export type Socks5LocalCustomProxy = {
  type: 'socks5-local';
  remoteIp: string;
  remotePort: number;
  remoteTransportProtocol: RelayProtocol;
  localPort: number;
};

export type Socks5RemoteCustomProxy = {
  type: 'socks5-remote';
  ip: string;
  port: number;
  authentication?: SocksAuth;
};

export type ShadowsocksCustomProxy = {
  type: 'shadowsocks';
  ip: string;
  port: number;
  password: string;
  cipher: ShadowsocksCipher;
};

export type CustomProxy = Socks5LocalCustomProxy | Socks5RemoteCustomProxy | ShadowsocksCustomProxy;
export type NamedCustomProxy = CustomProxy & { name: string };

export type DirectMethod = { type: 'direct' };
export type BridgesMethod = { type: 'bridges' };
export type EncryptedDnsProxy = { type: 'encrypted-dns-proxy' };
export type DomainFronting = { type: 'domain-fronting' };

export type AccessMethod =
  | DirectMethod
  | BridgesMethod
  | EncryptedDnsProxy
  | CustomProxy
  | DomainFronting;

export type NamedAccessMethod<T extends AccessMethod> = T & { name: string };

export type NewAccessMethodSetting<T extends AccessMethod = AccessMethod> = NamedAccessMethod<T> & {
  enabled: boolean;
};

export type AccessMethodSetting<T extends AccessMethod = AccessMethod> =
  NewAccessMethodSetting<T> & {
    id: string;
  };

export type ApiAccessMethodSettings = {
  direct: AccessMethodSetting<DirectMethod>;
  mullvadBridges: AccessMethodSetting<BridgesMethod>;
  encryptedDnsProxy: AccessMethodSetting<EncryptedDnsProxy>;
  domainFronting: AccessMethodSetting<DomainFronting>;
  custom: Array<AccessMethodSetting<CustomProxy>>;
};

export interface RelayOverride {
  hostname: string;
  ipv4AddrIn?: string;
  ipv6AddrIn?: string;
}

export function parseSocketAddress(socketAddrStr: string): ISocketAddress {
  const re = new RegExp(/(.+):(\d+)$/);
  const matches = socketAddrStr.match(re);

  if (!matches || matches.length < 3) {
    throw new Error(`Failed to parse socket address from address string '${socketAddrStr}'`);
  }
  const socketAddress: ISocketAddress = {
    host: matches[1],
    port: Number(matches[2]),
  };
  return socketAddress;
}

export function compareRelayLocationCount(lhs: RelayLocation, rhs: RelayLocation): boolean {
  if (
    ('count' in lhs || 'count' in rhs) &&
    !('count' in lhs && 'count' in rhs && lhs.count === rhs.count)
  ) {
    return false;
  }

  return compareRelayLocation(lhs, rhs);
}

export function compareRelayLocation(lhs: RelayLocation, rhs: RelayLocation): boolean {
  if (
    ('customList' in lhs || 'customList' in rhs) &&
    !('customList' in lhs && 'customList' in rhs && lhs.customList === rhs.customList)
  ) {
    return false;
  }

  return compareRelayLocationGeographical(lhs, rhs);
}

export function compareRelayLocationGeographical(lhs: RelayLocation, rhs: RelayLocation): boolean {
  if (
    ('country' in lhs || 'country' in rhs) &&
    !('country' in lhs && 'country' in rhs && lhs.country === rhs.country)
  ) {
    return false;
  }

  if (
    ('city' in lhs || 'city' in rhs) &&
    !('city' in lhs && 'city' in rhs && lhs.city === rhs.city)
  ) {
    return false;
  }

  if (
    ('hostname' in lhs || 'hostname' in rhs) &&
    !('hostname' in lhs && 'hostname' in rhs && lhs.hostname === rhs.hostname)
  ) {
    return false;
  }

  return true;
}

export function compareRelayLocationLoose(lhs?: RelayLocation, rhs?: RelayLocation) {
  if (lhs && rhs) {
    return compareRelayLocation(lhs, rhs);
  } else {
    return lhs === rhs;
  }
}
