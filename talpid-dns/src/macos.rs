#![allow(clippy::undocumented_unsafe_blocks)] // Remove me if you dare.

use parking_lot::Mutex;
use std::{
    collections::{BTreeSet, HashMap},
    fmt, mem,
    net::{IpAddr, SocketAddr},
    sync::{Arc, RwLock, mpsc as sync_mpsc},
    thread,
    time::Duration,
};
use system_configuration::{
    core_foundation::{
        array::CFArray,
        base::{CFType, TCFType, ToVoid},
        dictionary::{CFDictionary, CFMutableDictionary},
        number::CFNumber,
        propertylist::CFPropertyList,
        runloop::{CFRunLoop, CFRunLoopSource, kCFRunLoopCommonModes},
        string::CFString,
    },
    dynamic_store::{SCDynamicStore, SCDynamicStoreBuilder, SCDynamicStoreCallBackContext},
    sys::schema_definitions::{kSCPropNetDNSServerAddresses, kSCPropNetDNSServerPort},
};
use talpid_routing::debounce::BurstGuard;

use super::ResolvedDnsConfig;

pub type Result<T> = std::result::Result<T, Error>;

const DNS_PORT: u16 = 53;

/// Errors that can happen when setting/monitoring DNS on macOS.
#[derive(thiserror::Error, Debug)]
pub enum Error {
    /// Error while setting DNS servers
    #[error("Error while setting DNS servers")]
    SettingDnsFailed,

    /// Failed to initialize dynamic store
    #[error("Failed to initialize dynamic store")]
    DynamicStoreInitError,

    /// Failed to load DNS config
    #[error("Failed to load DNS config at path {0}")]
    LoadDnsConfigError(String),
}

const STATE_PATH_PATTERN: &str = "State:/Network/Service/.*/DNS";
const SETUP_PATH_PATTERN: &str = "Setup:/Network/Service/.*/DNS";

const BURST_BUFFER_PERIOD: Duration = Duration::from_millis(500);
const BURST_LONGEST_BUFFER_PERIOD: Duration = Duration::from_secs(5);

type ServicePath = String;
type DnsServer = String;

/// Minimal abstraction over `SCDynamicStore` operations used by [`State`] and [`DnsSettings`],
/// allowing deterministic unit testing against an in-memory store without modifying macOS
/// `configd`.
trait DynamicStore {
    fn get(&self, key: CFString) -> Option<CFPropertyList>;
    fn set(&self, key: CFString, value: CFDictionary) -> bool;
    fn remove(&self, key: CFString) -> bool;
    fn get_keys(&self, pattern: &str) -> Option<Vec<CFString>>;
}

impl DynamicStore for SCDynamicStore {
    fn get(&self, key: CFString) -> Option<CFPropertyList> {
        SCDynamicStore::get(self, key)
    }

    fn set(&self, key: CFString, value: CFDictionary) -> bool {
        SCDynamicStore::set(self, key, value)
    }

    fn remove(&self, key: CFString) -> bool {
        SCDynamicStore::remove(self, key)
    }

    fn get_keys(&self, pattern: &str) -> Option<Vec<CFString>> {
        SCDynamicStore::get_keys(self, pattern).map(|keys| keys.iter().map(|k| k.clone()).collect())
    }
}

struct State {
    /// The settings this monitor is currently enforcing as active settings.
    dns_settings: Option<DnsSettings>,
    /// The backup of all DNS settings. These are being applied back on reset.
    backup: HashMap<ServicePath, Option<DnsSettings>>,
}

impl State {
    fn new() -> Self {
        Self {
            dns_settings: None,
            backup: HashMap::new(),
        }
    }

    /// Construct [`DnsSettings`] from the arguments and apply the desired addresses to all network services.
    fn apply_new_config(
        &mut self,
        store: &impl DynamicStore,
        servers: &[IpAddr],
        port: u16,
    ) -> Result<()> {
        talpid_error::detect_flood!();

        let servers: Vec<DnsServer> = servers.iter().map(|ip| ip.to_string()).collect();
        let new_settings = DnsSettings::from_server_addresses(&servers, port);
        match &self.dns_settings {
            None => {
                self.dns_settings = Some(new_settings);
                self.update_and_apply_state(store);
            }
            Some(old_settings) => {
                if new_settings.server_addresses() != old_settings.server_addresses() {
                    for service_path in self.backup.keys() {
                        new_settings.save(store, service_path.as_str())?;
                    }
                    self.dns_settings = Some(new_settings);
                }
            }
        };

        Ok(())
    }

    /// Store changes to the DNS config, ignoring any changes that we have applied. Then apply our
    /// desired state to any services to which it has not already been applied.
    fn update_and_apply_state(&mut self, store: &impl DynamicStore) {
        let actual_state = read_all_dns(store);
        self.update_backup_state(&actual_state);
        self.apply_desired_state(store, &actual_state);
    }

    /// Store changes to the DNS config, ignoring any changes that we have applied. The operation is
    /// idempotent.
    fn update_backup_state(&mut self, actual_state: &HashMap<ServicePath, Option<DnsSettings>>) {
        let Some(ref desired_settings) = self.dns_settings else {
            return;
        };

        let prev_state = mem::take(&mut self.backup);
        let desired_set = desired_settings.server_addresses();

        self.backup = Self::merge_states(actual_state, prev_state, desired_set);
    }

    /// Merge `new_state` set by the OS with a previous `prev_state`, but ignore any service whose
    /// addresses are `ignore_addresses`.
    fn merge_states(
        new_state: &HashMap<ServicePath, Option<DnsSettings>>,
        mut prev_state: HashMap<ServicePath, Option<DnsSettings>>,
        ignore_addresses: BTreeSet<SocketAddr>,
    ) -> HashMap<ServicePath, Option<DnsSettings>> {
        let mut modified_state = HashMap::new();

        for (path, settings) in new_state {
            let old_entry = prev_state.remove(path);
            match settings {
                // If the service is using the desired addresses, don't save changes
                Some(settings) if settings.server_addresses() == ignore_addresses => {
                    let settings = old_entry.unwrap_or_else(|| Some(settings.to_owned()));
                    modified_state.insert(path.to_owned(), settings);
                }
                // Otherwise, save the new settings
                settings => {
                    let servers = settings
                        .as_ref()
                        .map(|settings| settings.format_addresses())
                        .unwrap_or_default();
                    log::debug!("Saving DNS settings [{}] for {}", servers, path);
                    modified_state.insert(path.to_owned(), settings.to_owned());
                }
            }
        }

        for path in prev_state.keys() {
            log::debug!("DNS removed for {path}");
        }

        modified_state
    }

    /// Apply the desired addresses to all network services. The operation is idempotent.
    fn apply_desired_state(
        &mut self,
        store: &impl DynamicStore,
        actual_state: &HashMap<ServicePath, Option<DnsSettings>>,
    ) {
        let Some(ref desired_settings) = self.dns_settings else {
            return;
        };
        let desired_set = desired_settings.server_addresses();

        for (path, settings) in actual_state {
            match settings {
                // Do nothing if the state is already what we want
                Some(settings) if settings.server_addresses() == desired_set => (),
                // Apply desired state to service
                _ => {
                    let path_cf = CFString::new(path);
                    if let Err(e) = desired_settings.save(store, path_cf) {
                        log::error!("Failed changing DNS for {}: {}", path, e);
                    }
                }
            }
        }
    }

    fn reset(&mut self, store: &impl DynamicStore) -> Result<()> {
        log::trace!("Restoring DNS settings to: {:#?}", self.backup);

        let actual_state = read_all_dns(store);
        self.update_backup_state(&actual_state);
        self.dns_settings.take();

        let old_backup = std::mem::take(&mut self.backup);

        for (service_path, settings) in old_backup {
            if let Some(settings) = settings {
                settings.save(store, service_path.as_str())?;
            } else {
                log::debug!("Removing DNS for {}", service_path);
                if !store.remove(CFString::new(&service_path)) {
                    return Err(Error::SettingDnsFailed);
                }
            }
        }
        Ok(())
    }
}

/// Holds the configuration for one service.
#[derive(Debug, Eq, PartialEq, Clone)]
struct DnsSettings {
    dict: CFDictionary,
}

unsafe impl Send for DnsSettings {}

impl DnsSettings {
    pub fn from_server_addresses(server_addresses: &[DnsServer], port: u16) -> Self {
        let mut mut_dict = CFMutableDictionary::new();
        if !server_addresses.is_empty() {
            let cf_string_servers: Vec<CFString> =
                server_addresses.iter().map(|s| CFString::new(s)).collect();
            let server_addresses_value = CFArray::from_CFTypes(&cf_string_servers).into_untyped();
            let server_addresses_key =
                unsafe { CFString::wrap_under_get_rule(kSCPropNetDNSServerAddresses) };
            mut_dict.add(
                &server_addresses_key.to_void(),
                &server_addresses_value.to_void(),
            );

            // Set port if non-standard
            if port != DNS_PORT {
                let server_port_key =
                    unsafe { CFString::wrap_under_get_rule(kSCPropNetDNSServerPort) };
                let server_port_value = CFNumber::from(i32::from(port));
                mut_dict.add(&server_port_key.to_void(), &server_port_value.to_void());
            }
        }
        let dict = mut_dict.to_immutable();
        DnsSettings { dict }
    }

    /// Get DNS settings for a given service path. Returns an error if the path does not exist or
    /// is not a dictionary.
    pub fn load<S: Into<CFString>>(store: &impl DynamicStore, path: S) -> Result<Self> {
        let cf_path = path.into();

        let dict = store
            .get(cf_path.clone())
            .and_then(CFPropertyList::downcast_into::<CFDictionary>)
            .ok_or(Error::LoadDnsConfigError(cf_path.to_string()))?;

        Ok(DnsSettings { dict })
    }

    /// Set the dynamic store entry at `path` to a dictionary these DNS settings.
    pub fn save<S: Into<CFString> + fmt::Display>(
        &self,
        store: &impl DynamicStore,
        path: S,
    ) -> Result<()> {
        log::trace!("Setting DNS to [{}] for {}", self.format_addresses(), path);
        if store.set(path.into(), self.dict.clone()) {
            Ok(())
        } else {
            Err(Error::SettingDnsFailed)
        }
    }

    pub fn server_addresses(&self) -> BTreeSet<SocketAddr> {
        let port = self
            .dict
            .find(unsafe { kSCPropNetDNSServerPort }.to_void())
            .map(|ptr| unsafe { CFType::wrap_under_get_rule(*ptr) })
            .and_then(|port| port.downcast::<CFNumber>())
            .and_then(|port| port.to_i32())
            .and_then(|port| u16::try_from(port).ok())
            .unwrap_or(DNS_PORT);

        self.dict
            .find(unsafe { kSCPropNetDNSServerAddresses }.to_void())
            .map(|array_ptr| unsafe { CFType::wrap_under_get_rule(*array_ptr) })
            .and_then(|array| array.downcast::<CFArray>())
            .and_then(Self::parse_cf_array_to_strings)
            .unwrap_or_default()
            .into_iter()
            .flat_map(|addr| addr.parse::<IpAddr>())
            .map(|ip| SocketAddr::new(ip, port))
            .collect()
    }

    fn format_addresses(&self) -> String {
        let mut s = String::new();
        for addr in self.server_addresses() {
            if !s.is_empty() {
                s.push_str(", ");
            }
            s.push_str(&addr.to_string());
        }
        s
    }

    /// Parses a CFArray into a Rust vector of Rust strings, if the array contains CFString
    /// instances only, otherwise `None` is returned.
    fn parse_cf_array_to_strings(array: CFArray) -> Option<Vec<String>> {
        let mut strings = Vec::new();
        for item_ptr in array.iter() {
            let item = unsafe { CFType::wrap_under_get_rule(*item_ptr) };
            if let Some(string) = item.downcast::<CFString>() {
                strings.push(string.to_string());
            } else {
                log::error!("DNS server entry is not a string: {:?}", item);
                return None;
            };
        }
        Some(strings)
    }
}

pub struct DnsMonitor {
    /// The backing "System Configuration framework" store, which allow us to access and detect
    /// changes to the device's network configuration.
    store: SCDynamicStore,
    /// The current DNS injection state. If this is `None` it means we are not injecting any DNS.
    /// When it's `Some(state)` we are actively making sure `state.dns_settings` is configured
    /// on all network interfaces.
    state: Arc<Mutex<State>>,
}

/// SAFETY: The `SCDynamicStore` can be sent to other threads since it doesn't share mutable state
/// with anything else.
unsafe impl Send for DnsMonitor {}

impl super::DnsMonitorT for DnsMonitor {
    type Error = Error;

    /// Creates and returns a new `DnsMonitor`. This spawns a background thread that will monitor
    /// DNS settings for all network interfaces. If any changes occur it will instantly reset
    /// the DNS settings for that interface back to the last server list set to this instance
    /// with `set_dns`.
    fn new() -> Result<Self> {
        let state = Arc::new(Mutex::new(State::new()));
        Self::spawn(state.clone())?;
        Ok(DnsMonitor {
            store: SCDynamicStoreBuilder::new("mullvad-dns")
                .build()
                .ok_or(Error::DynamicStoreInitError)?,
            state,
        })
    }

    /// Update the system config to use the DNS `config`.
    ///
    /// Note that the `interface` parameter does nothing on macOS. Since we can't configure DNS
    /// on the tunnel interface, we have to configure all interfaces.
    fn set(&mut self, _interface: &str, config: ResolvedDnsConfig) -> Result<()> {
        let port = config.port;
        let servers: Vec<_> = config.addresses().collect();

        let mut state = self.state.lock();
        state.apply_new_config(&self.store, &servers, port)
    }

    fn reset(&mut self) -> Result<()> {
        self.state.lock().reset(&self.store)
    }
}

impl DnsMonitor {
    /// Spawns the background thread running the CoreFoundation main loop and monitors the system
    /// for DNS changes.
    fn spawn(state: Arc<Mutex<State>>) -> Result<()> {
        let (result_tx, result_rx) = sync_mpsc::channel();
        thread::spawn(move || {
            match create_dynamic_store(state).and_then(|store| {
                store
                    .create_run_loop_source()
                    .ok_or(Error::DynamicStoreInitError)
            }) {
                Ok(run_loop_source) => {
                    result_tx.send(Ok(())).unwrap();
                    run_dynamic_store_runloop(run_loop_source);
                    // the Core Foundation main loop should only exit when macOS is shut down.
                    // If it exits in any other case, that would be a bug,
                    // and DNS monitoring would break.
                    //
                    // If we start seeing this happen on a running system, we should add error
                    // handling that tries to restart the main loop (or even the entire daemon).
                    log::warn!("Core Foundation main loop exited! Is macOS shutting down?");
                }
                Err(e) => result_tx.send(Err(e)).unwrap(),
            }
        });
        result_rx.recv().unwrap()
    }
}

/// Creates a `SCDynamicStore` that watches all network interfaces for changes to the DNS settings.
fn create_dynamic_store(state: Arc<Mutex<State>>) -> Result<SCDynamicStore> {
    struct StoreContainer {
        store: SCDynamicStore,
    }
    // SAFETY: The store is thread-safe
    unsafe impl Send for StoreContainer {}
    // SAFETY: The store is thread-safe
    unsafe impl Sync for StoreContainer {}

    let store_container: Arc<RwLock<Option<StoreContainer>>> = Arc::new(RwLock::new(None));
    let store_container_copy = store_container.clone();

    let update_trigger = BurstGuard::new(
        BURST_BUFFER_PERIOD,
        BURST_LONGEST_BUFFER_PERIOD,
        move || {
            if let Some(store) = &*store_container.read().unwrap() {
                state.lock().update_and_apply_state(&store.store);
            }
        },
    );

    let callback_context = SCDynamicStoreCallBackContext {
        callout: dns_change_callback,
        info: update_trigger,
    };

    let store = SCDynamicStoreBuilder::new("talpid-dns-monitor")
        .callback_context(callback_context)
        .build()
        .ok_or(Error::DynamicStoreInitError)?;

    let mut store_container = store_container_copy.write().unwrap();
    *store_container = Some(StoreContainer {
        store: store.clone(),
    });

    let watch_keys: CFArray<CFString> = CFArray::from_CFTypes(&[]);
    let watch_patterns = CFArray::from_CFTypes(&[
        CFString::new(STATE_PATH_PATTERN),
        CFString::new(SETUP_PATH_PATTERN),
    ]);

    if store.set_notification_keys(&watch_keys, &watch_patterns) {
        log::trace!("Registered for dynamic store notifications");
        Ok(store)
    } else {
        Err(Error::DynamicStoreInitError)
    }
}

fn run_dynamic_store_runloop(run_loop_source: CFRunLoopSource) {
    CFRunLoop::get_current().add_source(&run_loop_source, unsafe { kCFRunLoopCommonModes });

    log::trace!("Entering DNS CFRunLoop");
    CFRunLoop::run_current();
}

/// This function is called by the Core Foundation event loop when there is a change to one or more
/// watched dynamic store values. In our case we watch all DNS settings.
fn dns_change_callback(
    _store: SCDynamicStore,
    _changed_keys: CFArray<CFString>,
    state: &mut BurstGuard,
) {
    state.trigger();
}

/// Read all existing DNS settings and return them.
fn read_all_dns(store: &impl DynamicStore) -> HashMap<ServicePath, Option<DnsSettings>> {
    let mut settings: HashMap<_, _> = HashMap::new();
    // All "state" DNS, and all corresponding "setup" DNS even if they don't exist
    if let Some(paths) = store.get_keys(STATE_PATH_PATTERN) {
        for state_path in paths {
            let state_path_str = state_path.to_string();
            let setup_path_str = state_to_setup_path(&state_path_str).unwrap();
            settings.insert(state_path_str, DnsSettings::load(store, state_path).ok());
            settings.insert(
                setup_path_str.clone(),
                DnsSettings::load(store, setup_path_str.as_ref()).ok(),
            );
        }
    }
    // All "setup" DNS not already covered
    if let Some(paths) = store.get_keys(SETUP_PATH_PATTERN) {
        for setup_path in paths {
            let setup_path_str = setup_path.to_string();
            settings
                .entry(setup_path_str)
                .or_insert_with(|| DnsSettings::load(store, setup_path).ok());
        }
    }
    settings
}

fn state_to_setup_path(state_path: &str) -> Option<String> {
    if state_path.starts_with("State:/") {
        Some(state_path.replacen("State:/", "Setup:/", 1))
    } else {
        None
    }
}

#[cfg(test)]
mod test {
    use super::{
        DNS_PORT, DnsSettings, DynamicStore, SETUP_PATH_PATTERN, STATE_PATH_PATTERN, State,
    };
    use std::{
        cell::{Cell, RefCell},
        collections::{BTreeSet, HashMap},
        net::{IpAddr, SocketAddr},
    };
    use system_configuration::{
        core_foundation::{
            array::CFArray,
            base::{CFType, TCFType, ToVoid},
            dictionary::{CFDictionary, CFMutableDictionary},
            propertylist::{CFPropertyList, CFPropertyListSubClass},
            string::CFString,
        },
        sys::schema_definitions::kSCPropNetDNSServerAddresses,
    };

    /// In-memory `SCDynamicStore` double backed by real CoreFoundation dictionaries so tests can
    /// exercise `read_all_dns`, `DnsSettings::load`, `apply_new_config`, `update_and_apply_state`,
    /// and `reset` end-to-end while counting every write/remove operation.
    #[derive(Default)]
    struct MockDynamicStore {
        entries: RefCell<HashMap<String, CFDictionary>>,
        set_calls: Cell<usize>,
        remove_calls: Cell<usize>,
    }

    impl MockDynamicStore {
        fn insert_raw(&self, key: &str, dict: CFDictionary) {
            self.entries.borrow_mut().insert(key.to_owned(), dict);
        }

        fn get_dict(&self, key: &str) -> Option<CFDictionary> {
            self.entries.borrow().get(key).cloned()
        }

        fn set_calls(&self) -> usize {
            self.set_calls.get()
        }

        fn remove_calls(&self) -> usize {
            self.remove_calls.get()
        }

        fn matches_pattern(key: &str, pattern: &str) -> bool {
            match pattern {
                STATE_PATH_PATTERN => key
                    .strip_prefix("State:/Network/Service/")
                    .and_then(|rest| rest.strip_suffix("/DNS"))
                    .is_some_and(|service| !service.is_empty()),
                SETUP_PATH_PATTERN => key
                    .strip_prefix("Setup:/Network/Service/")
                    .and_then(|rest| rest.strip_suffix("/DNS"))
                    .is_some_and(|service| !service.is_empty()),
                _ => panic!("unexpected dynamic store pattern in test: {pattern}"),
            }
        }
    }

    impl DynamicStore for MockDynamicStore {
        fn get(&self, key: CFString) -> Option<CFPropertyList> {
            self.entries
                .borrow()
                .get(&key.to_string())
                .map(|dict| dict.to_CFPropertyList())
        }

        fn set(&self, key: CFString, value: CFDictionary) -> bool {
            self.set_calls.set(self.set_calls.get() + 1);
            self.entries.borrow_mut().insert(key.to_string(), value);
            true
        }

        fn remove(&self, key: CFString) -> bool {
            self.remove_calls.set(self.remove_calls.get() + 1);
            self.entries.borrow_mut().remove(&key.to_string()).is_some()
        }

        fn get_keys(&self, pattern: &str) -> Option<Vec<CFString>> {
            let keys: Vec<CFString> = self
                .entries
                .borrow()
                .keys()
                .filter(|key| Self::matches_pattern(key, pattern))
                .map(|key| CFString::new(key))
                .collect();
            Some(keys)
        }
    }

    fn make_cf_dict(pairs: &[(&str, &str)], server_addresses: Option<&[&str]>) -> CFDictionary {
        let mut dict = CFMutableDictionary::new();
        for (k, v) in pairs {
            let key = CFString::new(k);
            let value = CFString::new(v);
            dict.add(&key.to_void(), &value.to_void());
        }
        if let Some(servers) = server_addresses {
            let cf_servers: Vec<CFString> = servers.iter().map(|s| CFString::new(s)).collect();
            let array = CFArray::from_CFTypes(&cf_servers).into_untyped();
            let key = unsafe { CFString::wrap_under_get_rule(kSCPropNetDNSServerAddresses) };
            dict.add(&key.to_void(), &array.to_void());
        }
        dict.to_immutable()
    }

    fn read_string_prop(dict: &CFDictionary, key_name: &str) -> Option<String> {
        let key = CFString::new(key_name);
        dict.find(key.to_void())
            .map(|ptr| unsafe { CFType::wrap_under_get_rule(*ptr) })
            .and_then(|val| val.downcast::<CFString>())
            .map(|s| s.to_string())
    }

    /// The initial backup should equal whatever the first provided state is.
    #[test]
    fn test_backup_new_dns_config() {
        let prev_state = HashMap::new();

        let new_state = HashMap::from([
            ("a".to_owned(), None),
            (
                "b".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["1.2.3.4".to_owned()],
                    DNS_PORT,
                )),
            ),
            // One of our states already equals the desired state. It should be stored regardless.
            (
                "c".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["10.64.0.1".to_owned()],
                    DNS_PORT,
                )),
            ),
        ]);

        let desired_addresses: BTreeSet<SocketAddr> = ["10.64.0.1:53".parse().unwrap()].into();

        let merged_state = State::merge_states(&new_state, prev_state, desired_addresses);

        assert_eq!(merged_state, new_state);
    }

    /// Any changes equal to the desired state should be ignored. Other changes should be recorded.
    #[test]
    fn test_backup_ignore_desired_state() {
        let prev_state = HashMap::from([
            ("a".to_owned(), None),
            (
                "b".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["1.2.3.4".to_owned()],
                    DNS_PORT,
                )),
            ),
            (
                "c".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["10.64.0.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            (
                "d".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["1.3.3.7".to_owned()],
                    DNS_PORT,
                )),
            ),
        ]);
        let new_state = HashMap::from([
            // This change should be ignored
            (
                "a".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["10.64.0.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            // This change should be ignored
            (
                "b".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["10.64.0.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            // This change should be ignored
            (
                "c".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["4.3.2.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            // This change should NOT be ignored
            (
                "d".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["4.3.2.1".to_owned()],
                    DNS_PORT,
                )),
            ),
        ]);
        let expect_state = HashMap::from([
            ("a".to_owned(), None),
            (
                "b".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["1.2.3.4".to_owned()],
                    DNS_PORT,
                )),
            ),
            (
                "c".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["4.3.2.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            (
                "d".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["4.3.2.1".to_owned()],
                    DNS_PORT,
                )),
            ),
        ]);

        let desired_addresses: BTreeSet<SocketAddr> = ["10.64.0.1:53".parse().unwrap()].into();

        let merged_state = State::merge_states(&new_state, prev_state, desired_addresses);

        assert_eq!(merged_state, expect_state);
    }

    /// Services not specified in the new state should be removed from the backed up state
    #[test]
    fn test_backup_remove_dns_config() {
        let prev_state = HashMap::from([
            (
                "a".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["10.64.0.1".to_owned()],
                    DNS_PORT,
                )),
            ),
            (
                "b".to_owned(),
                Some(DnsSettings::from_server_addresses(
                    &["1.2.3.4".to_owned()],
                    DNS_PORT,
                )),
            ),
            ("c".to_owned(), None),
        ]);
        let new_state = HashMap::from([("c".to_owned(), None)]);
        let expected_state = new_state.clone();

        let desired_addresses: BTreeSet<SocketAddr> = ["10.64.0.1:53".parse().unwrap()].into();

        let merged_state = State::merge_states(&new_state, prev_state, desired_addresses);

        assert_eq!(merged_state, expected_state);
    }

    /// If DHCP provides an IP identical to our desired state, the tracked state will not reflect
    /// this. This is a known limitation.
    // TODO: This should actually succeed. If we happen to switch to a network whose IP equals
    //       the "desired IP", we should still back up the result.
    #[test]
    #[should_panic]
    fn test_backup_change_equals_desired_state() {
        let prev_state = HashMap::from([(
            "a".to_owned(),
            Some(DnsSettings::from_server_addresses(
                &["192.168.100.1".to_owned()],
                DNS_PORT,
            )),
        )]);
        let new_state = HashMap::from([(
            "a".to_owned(),
            Some(DnsSettings::from_server_addresses(
                &["192.168.1.1".to_owned()],
                DNS_PORT,
            )),
        )]);
        let expect_state = HashMap::from([(
            "a".to_owned(),
            Some(DnsSettings::from_server_addresses(
                &["192.168.1.1".to_owned()],
                DNS_PORT,
            )),
        )]);

        let desired_addresses: BTreeSet<SocketAddr> = ["192.168.1.1:53".parse().unwrap()].into();

        let merged_state = State::merge_states(&new_state, prev_state, desired_addresses);

        assert_eq!(merged_state, expect_state);
    }

    /// Regression test for dynamic State-only scoped services (such as macOS Wi-Fi Calling / IKEv2
    /// `ipsec0`) that have no `Setup:/Network/Service/<UUID>/Interface` entry.
    ///
    /// Previously, `DnsSettings::load` failed to resolve `Setup:/.../Interface/DeviceName` and
    /// returned `None` even after Mullvad wrote the desired DNS, causing an infinite ~550ms
    /// rewrite storm and deleting the service's original `State:/.../DNS` key on reset.
    #[test]
    fn test_state_only_scoped_ipsec_service_does_not_loop_and_restores() {
        let uuid = "1764C047-D778-4751-A129-A0C1140888AC";
        let state_service = format!("State:/Network/Service/{uuid}");
        let state_dns = format!("State:/Network/Service/{uuid}/DNS");
        let state_ipv6 = format!("State:/Network/Service/{uuid}/IPv6");
        let setup_dns = format!("Setup:/Network/Service/{uuid}/DNS");

        let original_ipsec_dns = make_cf_dict(
            &[("InterfaceName", "ipsec0")],
            Some(&["fd00:976a::9", "fd00:976a::10"]),
        );

        let store = MockDynamicStore::default();
        store.insert_raw(
            &state_service,
            make_cf_dict(&[("PrimaryRank", "Scoped")], None),
        );
        store.insert_raw(&state_dns, original_ipsec_dns.clone());
        store.insert_raw(
            &state_ipv6,
            make_cf_dict(&[("InterfaceName", "ipsec0")], None),
        );
        // Deliberately no Setup:/Network/Service/<uuid> or Setup:/.../Interface key.

        let mut state = State::new();
        let desired_ip: IpAddr = "127.92.102.225".parse().unwrap();
        let desired_set: BTreeSet<SocketAddr> = ["127.92.102.225:53".parse().unwrap()].into();

        state
            .apply_new_config(&store, &[desired_ip], DNS_PORT)
            .expect("apply_new_config should succeed");

        // Both State and Setup DNS keys must be overridden to Mullvad's resolver (zero DNS leak).
        assert_eq!(store.set_calls(), 2);
        assert_eq!(
            DnsSettings::load(&store, state_dns.as_str())
                .unwrap()
                .server_addresses(),
            desired_set
        );
        assert_eq!(
            DnsSettings::load(&store, setup_dns.as_str())
                .unwrap()
                .server_addresses(),
            desired_set
        );

        // Simulate repeated configd/BurstGuard callbacks: must converge with ZERO additional writes.
        for _ in 0..5 {
            state.update_and_apply_state(&store);
        }
        assert_eq!(
            store.set_calls(),
            2,
            "State-only ipsec0 service must not trigger rewrite loop on readback"
        );

        // Reset must restore the exact original State DNS dictionary (including InterfaceName) and
        // remove the synthetic Setup DNS key Mullvad created.
        state.reset(&store).expect("reset should succeed");
        let restored = store
            .get_dict(&state_dns)
            .expect("original State DNS key must be restored, not deleted");
        assert_eq!(restored, original_ipsec_dns);
        assert_eq!(
            read_string_prop(&restored, "InterfaceName").as_deref(),
            Some("ipsec0")
        );
        assert!(
            store.get_dict(&setup_dns).is_none(),
            "Setup DNS key that did not exist before connect must be removed on reset"
        );
        assert_eq!(store.remove_calls(), 1);
    }

    /// Regression test for NetworkExtension / VPN services (e.g., Tailscale, issue #10014) whose
    /// `Setup:/Network/Service/<UUID>/Interface` exists with `Type: VPN` but no `DeviceName`.
    #[test]
    fn test_nevpn_service_without_device_name_does_not_loop() {
        let uuid = "EE714B66-6D9B-4A07-8F9B-346F4319D8DF";
        let setup_iface = format!("Setup:/Network/Service/{uuid}/Interface");
        let setup_dns = format!("Setup:/Network/Service/{uuid}/DNS");

        let original_vpn_dns = make_cf_dict(&[], Some(&["100.100.100.100"]));

        let store = MockDynamicStore::default();
        store.insert_raw(&setup_iface, make_cf_dict(&[("Type", "VPN")], None));
        store.insert_raw(&setup_dns, original_vpn_dns.clone());

        let mut state = State::new();
        let desired_ip: IpAddr = "10.64.0.1".parse().unwrap();
        let desired_set: BTreeSet<SocketAddr> = ["10.64.0.1:53".parse().unwrap()].into();

        state
            .apply_new_config(&store, &[desired_ip], DNS_PORT)
            .expect("apply_new_config should succeed");
        assert_eq!(store.set_calls(), 1);
        assert_eq!(
            DnsSettings::load(&store, setup_dns.as_str())
                .unwrap()
                .server_addresses(),
            desired_set
        );

        for _ in 0..5 {
            state.update_and_apply_state(&store);
        }
        assert_eq!(
            store.set_calls(),
            1,
            "NEVPN service lacking DeviceName must not trigger rewrite loop"
        );

        state.reset(&store).expect("reset should succeed");
        assert_eq!(store.get_dict(&setup_dns), Some(original_vpn_dns));
        assert_eq!(store.remove_calls(), 0);
    }

    /// Verify DNS-leak protection stays intact: if macOS / CommCenter / IPConfiguration overwrites
    /// `State:/.../DNS` on either a normal physical interface or a State-only `ipsec0` service
    /// while connected, Mullvad immediately re-applies desired DNS, keeps `Setup:` protected,
    /// converges with zero further writes, and restores the updated OS DNS on disconnect.
    #[test]
    fn test_leak_protection_reapplies_when_os_overwrites_state_only_service() {
        let wifi_uuid = "A1DDB37D-4AEB-4731-AC80-DDACFD370AC8";
        let wifi_state_dns = format!("State:/Network/Service/{wifi_uuid}/DNS");
        let wifi_setup_dns = format!("Setup:/Network/Service/{wifi_uuid}/DNS");
        let wifi_setup_iface = format!("Setup:/Network/Service/{wifi_uuid}/Interface");

        let ipsec_uuid = "1764C047-D778-4751-A129-A0C1140888AC";
        let ipsec_state_dns = format!("State:/Network/Service/{ipsec_uuid}/DNS");
        let ipsec_setup_dns = format!("Setup:/Network/Service/{ipsec_uuid}/DNS");

        let original_wifi_setup_dns = make_cf_dict(&[], Some(&["1.1.1.1", "1.0.0.1"]));
        let store = MockDynamicStore::default();
        store.insert_raw(
            &wifi_setup_iface,
            make_cf_dict(&[("DeviceName", "en0")], None),
        );
        store.insert_raw(&wifi_state_dns, make_cf_dict(&[], Some(&["75.75.75.75"])));
        store.insert_raw(&wifi_setup_dns, original_wifi_setup_dns.clone());
        store.insert_raw(
            &ipsec_state_dns,
            make_cf_dict(
                &[("InterfaceName", "ipsec0")],
                Some(&["fd00:976a::9", "fd00:976a::10"]),
            ),
        );

        let mut state = State::new();
        let desired_ip: IpAddr = "127.92.102.225".parse().unwrap();
        let desired_set: BTreeSet<SocketAddr> = ["127.92.102.225:53".parse().unwrap()].into();

        state
            .apply_new_config(&store, &[desired_ip], DNS_PORT)
            .expect("apply_new_config should succeed");
        assert_eq!(store.set_calls(), 4);

        // Readback converges cleanly with 0 writes.
        state.update_and_apply_state(&store);
        assert_eq!(store.set_calls(), 4);

        // Simulate OS DHCP/RA and CommCenter overwriting both State DNS keys while Mullvad is on.
        let updated_wifi_state_dns = make_cf_dict(&[], Some(&["75.75.75.75", "75.75.76.76"]));
        let updated_ipsec_state_dns =
            make_cf_dict(&[("InterfaceName", "ipsec0")], Some(&["fd00:976a::11"]));
        store.insert_raw(&wifi_state_dns, updated_wifi_state_dns.clone());
        store.insert_raw(&ipsec_state_dns, updated_ipsec_state_dns.clone());

        state.update_and_apply_state(&store);

        // Only the 2 overwritten State keys should be re-enforced; both Setup keys stayed enforced.
        assert_eq!(store.set_calls(), 6);
        for key in [
            &wifi_state_dns,
            &wifi_setup_dns,
            &ipsec_state_dns,
            &ipsec_setup_dns,
        ] {
            assert_eq!(
                DnsSettings::load(&store, key.as_str())
                    .unwrap()
                    .server_addresses(),
                desired_set,
                "key {key} must be re-enforced to desired DNS"
            );
        }

        // Subsequent callback must converge with 0 additional writes.
        state.update_and_apply_state(&store);
        assert_eq!(store.set_calls(), 6);

        // Reset must restore the latest OS DNS for both State keys, original Wi-Fi Setup DNS,
        // and remove the synthetic ipsec0 Setup DNS key.
        state.reset(&store).expect("reset should succeed");
        assert_eq!(
            store.get_dict(&wifi_state_dns),
            Some(updated_wifi_state_dns)
        );
        assert_eq!(
            store.get_dict(&wifi_setup_dns),
            Some(original_wifi_setup_dns)
        );
        assert_eq!(
            store.get_dict(&ipsec_state_dns),
            Some(updated_ipsec_state_dns)
        );
        assert!(store.get_dict(&ipsec_setup_dns).is_none());
    }

    /// Verify non-standard DNS port round-trips and live desired-config updates on State-only
    /// services converge with zero loop writes.
    #[test]
    fn test_nonstandard_port_and_config_update_on_state_only_service() {
        let uuid = "1764C047-D778-4751-A129-A0C1140888AC";
        let state_dns = format!("State:/Network/Service/{uuid}/DNS");
        let setup_dns = format!("Setup:/Network/Service/{uuid}/DNS");
        let original_dns = make_cf_dict(&[("InterfaceName", "ipsec0")], Some(&["fd00:976a::9"]));

        let store = MockDynamicStore::default();
        store.insert_raw(&state_dns, original_dns.clone());

        let mut state = State::new();
        let initial_ip: IpAddr = "127.92.102.225".parse().unwrap();
        let initial_port = 5353;
        let initial_set: BTreeSet<SocketAddr> = ["127.92.102.225:5353".parse().unwrap()].into();

        state
            .apply_new_config(&store, &[initial_ip], initial_port)
            .expect("initial apply_new_config should succeed");
        assert_eq!(store.set_calls(), 2);
        assert_eq!(
            DnsSettings::load(&store, state_dns.as_str())
                .unwrap()
                .server_addresses(),
            initial_set
        );

        state.update_and_apply_state(&store);
        assert_eq!(store.set_calls(), 2);

        // Switch desired DNS servers & port while connected.
        let updated_ip: IpAddr = "10.64.0.1".parse().unwrap();
        let updated_set: BTreeSet<SocketAddr> = ["10.64.0.1:53".parse().unwrap()].into();
        state
            .apply_new_config(&store, &[updated_ip], DNS_PORT)
            .expect("second apply_new_config should succeed");
        assert_eq!(store.set_calls(), 4);
        assert_eq!(
            DnsSettings::load(&store, state_dns.as_str())
                .unwrap()
                .server_addresses(),
            updated_set
        );
        assert_eq!(
            DnsSettings::load(&store, setup_dns.as_str())
                .unwrap()
                .server_addresses(),
            updated_set
        );

        // Readback after live update must also converge with 0 additional writes.
        state.update_and_apply_state(&store);
        assert_eq!(store.set_calls(), 4);

        state.reset(&store).expect("reset should succeed");
        assert_eq!(store.get_dict(&state_dns), Some(original_dns));
        assert!(store.get_dict(&setup_dns).is_none());
    }
}
