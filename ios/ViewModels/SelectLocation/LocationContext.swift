public struct LocationContext {
    var customListAvailableLocations: [LocationNode]
    public var recents: [LocationNode]
    public var locations: [LocationNode]
    public var customLists: [LocationNode]
    public var filter: [SelectLocationFilter]
    public let selectLocation: (LocationNode) -> Void
    public var totalRelayCount: Int
    public var availableRelayCount: Int
    public var selectedLocation: LocationNode?

    public var isAutomaticLocation: Bool {
        selectedLocation is AutomaticLocationNode
    }

    public var isFilterOverridden: Bool {
        isAutomaticLocation && filter.contains(where: { $0.isOverriddenByAutomaticLocation })
    }

    init(
        recents: [LocationNode] = [],
        locations: [LocationNode] = [],
        customLists: [LocationNode] = [],
        filter: [SelectLocationFilter] = [],
        selectedLocation: LocationNode? = nil,
        connectedRelayHostname: String? = nil,
        totalRelayCount: Int = 0,
        availableRelayCount: Int = 0,
        selectLocation: @escaping (LocationNode) -> Void = { _ in }
    ) {
        self.recents = recents
        self.locations = locations
        self.customLists = customLists
        self.filter = filter
        self.totalRelayCount = totalRelayCount
        self.availableRelayCount = availableRelayCount
        self.selectLocation = selectLocation
        self.customListAvailableLocations = locations
    }

    public var relaysAreFiltered: Bool {
        (availableRelayCount < totalRelayCount) && !isAutomaticLocation
    }
}
