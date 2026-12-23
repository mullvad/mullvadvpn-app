import MullvadSettings
import MullvadTypes
import SwiftUI

public struct Hop {
    public let multihopContext: MultihopContext
    public let multihopState: MultihopState
    public let selectedLocation: LocationNode?
    public let filterCount: Int

    public init(
        multihopContext: MultihopContext,
        multihopState: MultihopState,
        selectedLocation: LocationNode?,
        filterCount: Int
    ) {
        self.multihopContext = multihopContext
        self.multihopState = multihopState
        self.selectedLocation = selectedLocation
        self.filterCount = filterCount
    }
    public var noMatchFound: NoMatchFoundReason? {
        if let selectedLocation {
            if let customListLocation = selectedLocation as? CustomListLocationNode {
                if customListLocation.children.isEmpty {
                    return .customListEmpty
                }
            }
            if !selectedLocation.isActive {
                return .selectionInactive
            } else {
                return nil
            }
        }
        return .noSelection
    }

    public var icon: Image {
        return if noMatchFound != nil {
            .mullvadIconError
        } else {
            switch multihopContext {
            case .entry:
                if multihopState.isWhenNeeded && selectedLocation is AutomaticLocationNode {
                    .mullvadIconMultihopWhenNeeded
                } else {
                    .mullvadIconMultihopAlways
                }
            case .exit:
                .mullvadLocation
            }
        }
    }

    public enum NoMatchFoundReason {
        // Previous selection is no longer valid with filters, settings or simply disappeared from the relay list
        case noSelection
        // A location is inactive when all containing relays are inactive (offline)
        case selectionInactive
        // A selected custom list has no locations with current filters settings or is simply empty.
        case customListEmpty

        // Could me more detailed in the future
        public var description: LocalizedStringKey {
            "No servers match your settings, try changing server or other settings."
        }
    }
}
