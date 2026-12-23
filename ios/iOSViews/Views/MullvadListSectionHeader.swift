import SwiftUI
import ViewModels

public struct MullvadListSectionHeader: View {
    public struct Accessory: Identifiable {
        public enum Face: Hashable {
            case text(String)
            case icon(ImageResource)
        }
        public typealias ID = Face
        public let face: Face
        public let accessibilityId: AccessibilityIdentifier?
        public let accessibilityLabel: LocalizedStringKey?
        public let accessibilityHint: LocalizedStringKey?
        public let action: () -> Void
        public var id: ID { face }
    }
    public let title: LocalizedStringKey
    public let subtitle: LocalizedStringKey?
    public let accessories: [Accessory]

    public init(title: LocalizedStringKey, subtitle: LocalizedStringKey? = nil, accessories: [Accessory] = []) {
        self.title = title
        self.subtitle = subtitle
        self.accessories = accessories
    }

    public var body: some View {
        HStack {
            Text(title)
                .font(.mullvadTinySemiBold)
                .foregroundStyle(Color.mullvadTextSecondary)
                .layoutPriority(1)
            Rectangle()
                .frame(height: 1)
                .foregroundStyle(Color.mullvadTextPrimary.opacity(0.2))
            if let subtitle {
                Text(subtitle)
                    .font(.mullvadTiny)
                    .foregroundStyle(Color.mullvadTextSecondary)
                    .layoutPriority(1)
            }
            ForEach(accessories) { accessory in
                accessoryView(accessory)
                    .foregroundStyle(Color.mullvadTextSecondary)
            }
        }
        .frame(minHeight: 44, alignment: .center)
        .accessibilityAddTraits(.isHeader)
    }

    public func accessoryView(_ accessory: Accessory) -> some View {
        Button(
            action: accessory.action,
            label: { accessoryFaceView(accessory.face) }
        )
        .ifLet(accessory.accessibilityLabel) { $0.accessibilityLabel($1) }
        .ifLet(accessory.accessibilityHint) { $0.accessibilityHint($1) }
        .ifLet(accessory.accessibilityId) { $0.accessibilityIdentifier($1.asString) }
    }

    public func accessoryFaceView(_ face: Accessory.Face) -> some View {
        switch face {
        case .icon(let imageResource):
            Image(imageResource)
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(height: 24)
                .typeErase()
        case .text(let text):
            Text(text)
                .font(.mullvadTinySemiBold)
                .underline()
                .typeErase()
        }
    }
}

// MARK: convenience initialisers for accessories
extension MullvadListSectionHeader.Accessory {
    public init(
        _ text: String,
        accessibilityId: AccessibilityIdentifier? = nil,
        accessibilityLabel: LocalizedStringKey? = nil,
        accessibilityHint: LocalizedStringKey? = nil,
        action: @escaping () -> Void
    ) {
        self.init(
            face: Face.text(text),
            accessibilityId: accessibilityId,
            accessibilityLabel: accessibilityLabel,
            accessibilityHint: accessibilityHint,
            action: action
        )
    }

    public init(
        _ icon: ImageResource,
        accessibilityId: AccessibilityIdentifier? = nil,
        accessibilityLabel: LocalizedStringKey? = nil,
        accessibilityHint: LocalizedStringKey? = nil,
        action: @escaping () -> Void
    ) {
        self.init(
            face: Face.icon(icon),
            accessibilityId: accessibilityId,
            accessibilityLabel: accessibilityLabel,
            accessibilityHint: accessibilityHint,
            action: action
        )
    }
}

#Preview {
    VStack {
        MullvadListSectionHeader(title: "Custom lists").background(Color.mullvadBackground)
        MullvadListSectionHeader(
            title: "Custom lists", subtitle: "Showing 32 of 194",
            accessories: [
                .init(
                    .iconReload,
                    action: {
                        print("Reload")
                    }),
                .init(
                    .iconAdd,
                    action: {
                        print("Add")
                    }),
            ]
        ).background(Color.mullvadBackground)
        MullvadListSectionHeader(
            title: "Custom lists",
            accessories: [
                .init(
                    "Text button",
                    action: {
                        print("Text button")
                    })
            ]
        ).background(Color.mullvadBackground)
    }
}
