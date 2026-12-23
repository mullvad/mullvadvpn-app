import Combine
import Interactors
import MullvadREST
import MullvadSettings
import MullvadTypes
import Services
import SwiftUI

@MainActor
public protocol SelectLocationViewModel: AnyObject, Observable {
    var exitContext: LocationContext { get set }
    var entryContext: LocationContext { get set }
    var multihopContext: MultihopContext { get set }
    var searchText: String { get set }
    var showMultihopInfo: Bool { get }
    var isMultihopActive: Bool { get }
    var connectedEntryLocation: Location? { get }
    var multihopState: MultihopState { get set }
    var isRecentsEnabled: Bool { get }
    func onFilterTapped(_ filter: SelectLocationFilter)
    func onFilterRemoved(_ filter: SelectLocationFilter)
    func addLocationToCustomList(location: LocationNode, customListName: String)
    func removeLocationFromCustomList(location: LocationNode, customListName: String)
    func save(list: CustomList) throws
    func delete(customList: CustomList)
    func didFinish()
    func showDaitaSettings()
    func showFilterView(context: MultihopContext)
    func filtersWillBeOverridden(_ state: MultihopState) -> Bool
    func filtersWillBeOverridden(_ node: LocationNode) -> Bool
    func multihopStateIsIncompatible(_ state: MultihopState) -> Bool
    func toggleRecents()
    func manuallyFetchRelayList()
    func customListsChanged()
    // remove when proper dependency injection is in place
    var customListInteractor: CustomListInteractorProtocol { get }
}

public struct SelectLocationDelegate {
    let showDaitaSettings: () -> Void
    let showObfuscationSettings: () -> Void
    let showIpVersionSettings: () -> Void
    let showFilterView: (MultihopContext) -> Void
    let didSelectExitRelayLocations: (RelayConstraint<UserSelectedRelays>) -> Void
    let didSelectEntryRelayLocations: (RelayConstraint<UserSelectedRelays>) -> Void
    let didFinish: () -> Void

    public init(
        showDaitaSettings: @escaping () -> Void,
        showObfuscationSettings: @escaping () -> Void,
        showIpVersionSettings: @escaping () -> Void,
        showFilterView: @escaping (MultihopContext) -> Void,
        didSelectExitRelayLocations: @escaping (RelayConstraint<UserSelectedRelays>) -> Void,
        didSelectEntryRelayLocations: @escaping (RelayConstraint<UserSelectedRelays>) -> Void,
        didFinish: @escaping () -> Void
    ) {
        self.showDaitaSettings = showDaitaSettings
        self.showObfuscationSettings = showObfuscationSettings
        self.showIpVersionSettings = showIpVersionSettings
        self.showFilterView = showFilterView
        self.didSelectExitRelayLocations = didSelectExitRelayLocations
        self.didSelectEntryRelayLocations = didSelectEntryRelayLocations
        self.didFinish = didFinish
    }
}

@MainActor
@Observable
public class SelectLocationViewModelImpl: SelectLocationViewModel {
    public var isMultihopActive: Bool = false
    public var isRecentsEnabled: Bool = true
    public var multihopContext: MultihopContext = .exit
    public var exitContext = LocationContext()
    public var entryContext = LocationContext()
    public var searchText: String = "" {
        didSet {
            if oldValue == searchText { return }
            search(searchText: searchText)
            if searchText == "" {
                updateSelections()
            }
        }
    }
    public var showMultihopInfo: Bool = false

    public var multihopState: MultihopState {
        didSet {
            tunnelManager.updateSettings([.multihop(multihopState)])
        }
    }

    public var connectedEntryLocation: Location? {
        tunnelManager.tunnelStatus.state.relays?.entry?.location
    }

    private let exitLocationsDataSource = AllLocationDataSource()
    private let entryLocationsDataSource = AllLocationDataSource()
    private let entryCustomListsDataSource: CustomListsDataSource
    private let exitCustomListsDataSource: CustomListsDataSource
    private let entryRecentsDataSource: RecentListDataSource
    private let exitRecentsDataSource: RecentListDataSource

    private let relaySelector: RelaySelectorProtocol
    private let relayCacheTracker: RelayCacheTrackerProtocol
    private let tunnelManager: TunnelManager
    public let customListInteractor: CustomListInteractorProtocol
    private let recentsInteractor: RecentsInteractorProtocol
    @ObservationIgnored private var tunnelObserver: TunnelBlockObserver?
    private let delegate: SelectLocationDelegate
    @ObservationIgnored private var cancellables = Set<Combine.AnyCancellable>()

    private var allLocations: [LocationNode] {
        exitContext.locations + exitContext.customLists + entryContext.locations + entryContext.customLists
    }

    public init(
        tunnelManager: TunnelManager,
        relaySelector: RelaySelectorProtocol,
        relayCacheTracker: RelayCacheTrackerProtocol,
        customListRepository: CustomListRepositoryProtocol,
        recentConnectionsRepository: RecentConnectionsRepositoryProtocol,
        delegate: SelectLocationDelegate
    ) {
        self.tunnelManager = tunnelManager
        self.relaySelector = relaySelector
        self.relayCacheTracker = relayCacheTracker
        self.customListInteractor = CustomListInteractor(
            tunnelManager: tunnelManager,
            repository: customListRepository,
            recentsRepository: recentConnectionsRepository,
            relaySelector: relaySelector
        )
        self.recentsInteractor = RecentsInteractor(
            selectedEntryConstraint: tunnelManager.settings.relayConstraints.entryLocations,
            selectedExitConstraint: tunnelManager.settings.relayConstraints.exitLocations,
            repository: recentConnectionsRepository)

        self.delegate = delegate
        multihopState = tunnelManager.settings.tunnelMultihopState

        self.entryCustomListsDataSource = CustomListsDataSource(
            repository: customListRepository
        )
        self.exitCustomListsDataSource = CustomListsDataSource(
            repository: customListRepository
        )

        self.entryRecentsDataSource = RecentListDataSource(
            entryLocationsDataSource, customListsDataSource: entryCustomListsDataSource)
        self.exitRecentsDataSource = RecentListDataSource(
            exitLocationsDataSource, customListsDataSource: exitCustomListsDataSource)

        // Reactively keep `isRecentsEnabled` in sync with the interactor's enabled state.
        recentsInteractor
            .isEnabledPublisher
            .sink(receiveValue: { [weak self] isEnabled in
                guard let self else { return }
                reloadAllDataSources()
                updateSelections()
                isRecentsEnabled = isEnabled
            })
            .store(in: &cancellables)

        self.entryContext = LocationContext(
            filter: SelectLocationFilter.getActiveFilters(tunnelManager.settings).0,
            selectLocation: { [weak self] location in
                guard let self else { return }

                let constraint: RelayConstraint<UserSelectedRelays> =
                    if location is AutomaticLocationNode {
                        .any
                    } else {
                        .only(location.userSelectedRelays)
                    }

                recentsInteractor.updateSelectedLocations(constraint, for: .entry)
                delegate.didSelectEntryRelayLocations(constraint)

                multihopContext = .exit
            }
        )
        self.exitContext = LocationContext(
            filter: SelectLocationFilter.getActiveFilters(tunnelManager.settings).1,
            selectLocation: { [weak self] location in
                guard let self else { return }

                let constraint = RelayConstraint.only(location.userSelectedRelays)

                recentsInteractor.updateSelectedLocations(constraint, for: .exit)
                delegate.didSelectExitRelayLocations(constraint)
            }
        )
        let tunnelObserver =
            TunnelBlockObserver(
                didUpdateTunnelStatus: { [weak self] _, status in
                    self?.updateMultihopState()
                    self?.updateConnectedLocations(status)
                },
                didUpdateTunnelSettings: { [weak self] _, settings in
                    guard let self else { return }

                    updateMultihopState()
                    reloadAllDataSources()
                    updateSelections()
                    updateConnectedLocations(tunnelManager.tunnelStatus)

                    if !searchText.isEmpty {
                        search(searchText: searchText)
                    }

                    let (activeEntryFilter, activeExitFilter) = SelectLocationFilter.getActiveFilters(
                        settings
                    )
                    entryContext.filter = activeEntryFilter
                    exitContext.filter = activeExitFilter

                    if !multihopState.isAlways {
                        multihopContext = .exit
                    }
                }
            )

        tunnelManager.addObserver(tunnelObserver)
        self.tunnelObserver = tunnelObserver

        updateMultihopState()
        reloadAllDataSources()
        updateSelections()
        updateConnectedLocations(tunnelManager.tunnelStatus)
    }

    deinit {
        guard let tunnelObserver else { return }
        tunnelManager.removeObserver(tunnelObserver)
    }

    public func filtersWillBeOverridden(_ state: MultihopState) -> Bool {
        let validator = MultihopValidator(
            tunnelSettings: tunnelManager.settings,
            relaySelector: tunnelManager.relaySelector
        )
        return validator.stateWillOverrideFilters(state)
    }

    public func filtersWillBeOverridden(_ node: LocationNode) -> Bool {
        let validator = MultihopValidator(
            tunnelSettings: tunnelManager.settings,
            relaySelector: tunnelManager.relaySelector
        )
        return validator.locationWillOverrideFilters(node, context: multihopContext)
    }

    public func multihopStateIsIncompatible(_ state: MultihopState) -> Bool {
        let validator = MultihopValidator(
            tunnelSettings: tunnelManager.settings,
            relaySelector: tunnelManager.relaySelector
        )
        return validator.stateIsIncompatible(state)
    }

    public func onFilterTapped(_ filter: SelectLocationFilter) {
        switch filter {
        case .owned, .rented, .provider:
            delegate.showFilterView(multihopContext)
        case .daita:
            delegate.showDaitaSettings()
        case .obfuscation:
            delegate.showObfuscationSettings()
        case .ipv6:
            delegate.showIpVersionSettings()
        }
    }

    public func onFilterRemoved(_ filter: SelectLocationFilter) {
        var relayConstraints = tunnelManager.settings.relayConstraints

        switch filter {
        case .owned, .rented:
            guard var filter = relayConstraints.filterConstraint(for: multihopContext).value else { return }
            filter.ownership = .any
            relayConstraints.setFilterConstraint(.only(filter), for: multihopContext)
            tunnelManager.updateSettings([.relayConstraints(relayConstraints)])
        case .provider:
            guard var filter = relayConstraints.filterConstraint(for: multihopContext).value else { return }
            filter.providers = .any
            relayConstraints.setFilterConstraint(.only(filter), for: multihopContext)
            tunnelManager.updateSettings([.relayConstraints(relayConstraints)])
        default:
            break
        }
    }

    public func addLocationToCustomList(location: LocationNode, customListName: String) {
        try? customListInteractor
            .addLocationToCustomList(
                relayLocations: location.locations,
                customListName: customListName
            )
        customListsChanged()
    }

    public func removeLocationFromCustomList(
        location: LocationNode,
        customListName: String
    ) {
        try? customListInteractor
            .removeLocationFromCustomList(
                relayLocations: location.locations,
                customListName: customListName
            )
        customListsChanged()
    }

    // MARK: - CustomListInteractorProtocol
    func fetch(by id: UUID) -> CustomList? {
        customListInteractor.fetch(by: id)
    }

    public func save(list: CustomList) throws {
        try customListInteractor.save(list: list)
        customListsChanged()
    }

    public func delete(customList: CustomList) {
        customListInteractor.delete(customList: customList)
        customListsChanged()
    }

    func addLocationToCustomList(relayLocations: [RelayLocation], customListName: String) throws {
        try customListInteractor.addLocationToCustomList(
            relayLocations: relayLocations,
            customListName: customListName
        )
        customListsChanged()
    }

    func removeLocationFromCustomList(relayLocations: [RelayLocation], customListName: String) throws {
        try customListInteractor.removeLocationFromCustomList(
            relayLocations: relayLocations, customListName: customListName)
        customListsChanged()
    }

    //MARK: -
    public func customListsChanged() {
        refreshCustomLists()
        refreshRecents()
        updateSelections()
        updateConnectedLocations(tunnelManager.tunnelStatus)
    }

    public func didFinish() {
        delegate.didFinish()
    }

    public func showDaitaSettings() {
        delegate.showDaitaSettings()
    }

    public func showFilterView(context: MultihopContext) {
        delegate.showFilterView(context)
    }

    public func toggleRecents() {
        recentsInteractor.toggle()
    }

    public func manuallyFetchRelayList() {
        _ = relayCacheTracker.fetchRelays { [weak self] _ in
            guard let self else { return }
            reloadAllDataSources()
            updateSelections()
            updateConnectedLocations(tunnelManager.tunnelStatus)
        }
    }

    private func reloadAllDataSources() {
        fetchLocations()
        refreshCustomLists()
        refreshRecents()
    }

    private func refreshRecents() {
        entryRecentsDataSource.reload(recentsInteractor.fetch(context: .entry))
        exitRecentsDataSource.reload(recentsInteractor.fetch(context: .exit))

        entryContext.recents = entryRecentsDataSource.nodes
        exitContext.recents = exitRecentsDataSource.nodes
    }

    private func refreshCustomLists() {
        exitCustomListsDataSource.reload(allLocationNodes: exitContext.locations)
        entryCustomListsDataSource.reload(allLocationNodes: entryContext.locations)

        exitContext.customLists = exitCustomListsDataSource.nodes
        entryContext.customLists = entryCustomListsDataSource.nodes
    }

    private func fetchLocations() {
        let relaysCandidates = try? relaySelector.findCandidates(
            tunnelSettings: tunnelManager.settings.withAnyLocation,
            includeInactive: true
        )
        if let allRelaysCandidates = try? relaySelector.findCandidates(
            tunnelSettings: .init(
                tunnelMultihopState: tunnelManager.settings.tunnelMultihopState
            ),
            includeInactive: true
        ) {
            entryContext.totalRelayCount = allRelaysCandidates.entryRelays?.count ?? 0
            exitContext.totalRelayCount = allRelaysCandidates.exitRelays.count
        } else {
            entryContext.totalRelayCount = 0
            exitContext.totalRelayCount = 0
        }
        if let relaysCandidates {
            exitLocationsDataSource
                .reload(relaysCandidates.exitRelays.toLocationRelays())
            exitContext.locations = exitLocationsDataSource.nodes
            exitContext.customListAvailableLocations = exitLocationsDataSource.nodes
            exitContext.availableRelayCount = relaysCandidates.exitRelays.count

            if let entryRelays = relaysCandidates.entryRelays {
                entryLocationsDataSource.reload(entryRelays.toLocationRelays())
                entryContext.customListAvailableLocations = entryLocationsDataSource.nodes

                if tunnelManager.settings.tunnelMultihopState.isAlways {
                    entryLocationsDataSource.addAutomaticLocationNode()
                }

                entryContext.locations = entryLocationsDataSource.nodes
                entryContext.availableRelayCount = entryRelays.count
            }
        } else {
            entryContext.locations = []
            exitContext.locations = []
        }
    }

    private func updateConnectedLocations(_ status: TunnelStatus) {
        let relayConstraints = tunnelManager.settings.relayConstraints
        let selectedRelays = status.state.relays

        ([
            entryCustomListsDataSource,
            entryLocationsDataSource,
            entryRecentsDataSource,
        ] as [LocationDataSourceProtocol]).forEach {
            $0.setConnectedRelay(
                relayConstraint: relayConstraints.entryLocations,
                selectedRelay: selectedRelays?.entry
            )
        }

        ([
            exitCustomListsDataSource,
            exitLocationsDataSource,
            exitRecentsDataSource,
        ] as [LocationDataSourceProtocol]).forEach {
            $0.setConnectedRelay(
                relayConstraint: relayConstraints.exitLocations,
                selectedRelay: selectedRelays?.exit
            )
        }
    }

    private func search(searchText: String) {
        exitContext.locations = exitLocationsDataSource.search(by: searchText)
        exitContext.customLists = exitCustomListsDataSource.search(by: searchText)
        entryContext.locations = entryLocationsDataSource.search(by: searchText)
        entryContext.customLists = entryCustomListsDataSource.search(by: searchText)
    }

    private func updateSelections() {
        let exclusionCandidates = try? relaySelector.findCandidates(
            tunnelSettings: tunnelManager.settings,
            includeInactive: false
        )

        let updateLocationsDataSources:
            (
                [LocationDataSourceProtocol],
                RelayConstraint<UserSelectedRelays>,
                MultihopContext
            ) -> Void = { dataSources, selected, context in
                dataSources.forEach {
                    if let selectedNode = $0.setSelectedNode(constraint: selected) {
                        switch context {
                        case .entry:
                            self.entryContext.selectedLocation = selectedNode
                        case .exit:
                            self.exitContext.selectedLocation = selectedNode
                        }
                    }

                    // When multihopping, the UI should show what servers cannot be selected based on what was
                    // selected in the "other" hop. For each hop, either entry or exit, do:
                    // 1. Get the other hop's relays that match the current hop.
                    // 2. If there's only one match, that means - by deduction - that this is the same relay
                    //    that was selected in the current hop.
                    // 3. Update the matching node to be excluded in its data source.
                    if self.multihopState.isAlways {
                        switch context {
                        case .entry:
                            if let candidates = exclusionCandidates?.exitRelays, candidates.count == 1,
                                let relay = candidates.first?.relay
                            {
                                $0.setExcludedNode(hostname: relay.hostname)
                            }
                        case .exit:
                            if let candidates = exclusionCandidates?.entryRelays, candidates.count == 1,
                                let relay = candidates.first?.relay
                            {
                                $0.setExcludedNode(hostname: relay.hostname)
                            }
                        }
                    }
                }
            }

        entryContext.selectedLocation = nil
        exitContext.selectedLocation = nil

        updateLocationsDataSources(
            [entryRecentsDataSource, entryLocationsDataSource, entryCustomListsDataSource],
            tunnelManager.settings.relayConstraints.entryLocations,
            .entry
        )
        updateLocationsDataSources(
            [exitRecentsDataSource, exitLocationsDataSource, exitCustomListsDataSource],
            tunnelManager.settings.relayConstraints.exitLocations,
            .exit
        )
    }

    private func updateMultihopState() {
        let newState = tunnelManager.settings.tunnelMultihopState
        if multihopState != newState {
            multihopState = newState
        }

        let whenNeededIsActive = multihopState.isWhenNeeded && connectedEntryLocation != nil
        showMultihopInfo = whenNeededIsActive
        isMultihopActive = whenNeededIsActive || multihopState.isAlways
    }
}

extension SelectLocationViewModel {
    var currentLocationContext: LocationContext {
        switch multihopContext {
        case .entry: entryContext
        case .exit: exitContext
        }
    }

    public var visibleFilterChips: [SelectLocationFilter] {
        switch (multihopContext, multihopState) {
        case (.entry, .whenNeeded): []
        default: currentLocationContext.filter
        }
    }
}

extension MultihopState {
    public var icon: Image {
        switch self {
        case .always:
            .mullvadIconMultihopAlways
        case .never:
            .mullvadIconMultihopNever
        case .whenNeeded:
            .mullvadIconMultihopWhenNeeded
        }
    }
}
