import SwiftUI

public struct PressedExposingButton<Content: View>: View {
    public init(
        action: @escaping () -> Void,
        label: @escaping () -> Content,
        onPressedChange: ((Bool) -> Void)?,
        disabled: Bool
    ) {
        self.action = action
        self.label = label
        self.onPressedChange = onPressedChange
        self.disabled = disabled
    }

    public let action: () -> Void
    public let label: () -> Content
    public let onPressedChange: ((Bool) -> Void)?
    public let disabled: Bool

    public struct MyButtonStyle: ButtonStyle {
        public init(
            action: @escaping () -> Void,
            label: @escaping () -> Content,
            onPressedChange: ((Bool) -> Void)?,
            disabled: Bool
        ) {
            self.action = action
            self.label = label
            self.onPressedChange = onPressedChange
            self.disabled = disabled
        }

        public let action: () -> Void
        public let label: () -> Content
        public let onPressedChange: ((Bool) -> Void)?
        public let disabled: Bool

        public func makeBody(configuration: Configuration) -> some View {
            configuration.label
                .onChange(of: configuration.isPressed) {
                    if !disabled {
                        onPressedChange?(configuration.isPressed)
                    }
                }
                .opacity(configuration.isPressed && !disabled ? 0.6 : 1.0)
        }
    }

    public var body: some View {
        Button(action: action, label: label)
            .buttonStyle(
                MyButtonStyle(
                    action: action,
                    label: label,
                    onPressedChange: onPressedChange,
                    disabled: disabled
                )
            )
    }
}
