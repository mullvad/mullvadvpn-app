import SwiftUI
import ViewModels

public struct MullvadAlert: Identifiable, Equatable {
    public enum AlertType {
        case none
        case info
        case warning
        case error
    }

    public enum DismissButtonPosition {
        case top
        case bottom
    }

    public struct Action: Identifiable {
        public let id = UUID()
        public let type: MullvadButton.Style
        public let title: LocalizedStringKey
        public let identifier: AccessibilityIdentifier?
        public let handler: () async -> Void

        public init(
            type: MullvadButton.Style,
            title: LocalizedStringKey,
            identifier: AccessibilityIdentifier? = nil,
            handler: @escaping () async -> Void
        ) {
            self.type = type
            self.title = title
            self.identifier = identifier
            self.handler = handler
        }
    }

    public let id = UUID()
    public let type: AlertType
    public let title: LocalizedStringKey?
    public let messages: [LocalizedStringKey]
    public let customView: AnyView?
    public let actions: [Action]

    public init(
        type: AlertType,
        title: LocalizedStringKey? = nil,
        messages: [LocalizedStringKey] = [],
        customView: AnyView? = nil,
        actions: [Action] = []
    ) {
        self.type = type
        self.title = title
        self.messages = messages
        self.customView = customView
        self.actions = actions
    }

    public static func == (lhs: MullvadAlert, rhs: MullvadAlert) -> Bool {
        lhs.id == rhs.id
    }
}

public struct MullvadInputAlert: Identifiable, Equatable {
    public struct Action {
        public init(
            type: MullvadButton.Style,
            title: LocalizedStringKey,
            identifier: AccessibilityIdentifier?,
            handler: @escaping (String) async -> Void
        ) {
            self.type = type
            self.title = title
            self.identifier = identifier
            self.handler = handler
        }

        public let type: MullvadButton.Style
        public let title: LocalizedStringKey
        public let identifier: AccessibilityIdentifier?
        public let handler: (String) async -> Void
    }

    public let id = UUID()
    public let title: LocalizedStringKey
    public let placeholder: LocalizedStringKey
    public let action: Action
    public let validate: ((String) -> Bool)?
    public let dismissButtonTitle: LocalizedStringKey

    public static func == (lhs: MullvadInputAlert, rhs: MullvadInputAlert) -> Bool {
        lhs.id == rhs.id
    }
}

public struct AlertModifier: ViewModifier {
    @Binding public var alert: MullvadAlert?
    @State public var loading = false
    @State private var internalAlert: MullvadAlert?
    @State private var scrollViewHeight: CGFloat = 0

    public func showWithoutAnimation() {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            internalAlert = alert
        }
    }

    public func body(content: Content) -> some View {
        content
            .fullScreenCover(item: $internalAlert) { alert in
                alertView(for: alert)
            }
            .onChange(of: alert) {
                showWithoutAnimation()
            }
            .onAppear {
                showWithoutAnimation()
            }
    }

    @ViewBuilder
    private func alertView(for alert: MullvadAlert) -> some View {
        VStack {
            Spacer()
            alertContent(for: alert)
            Spacer()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(.alertContainerView)
        .padding()
        .background(ClearBackgroundView())
    }

    @ViewBuilder
    private func alertContent(for alert: MullvadAlert) -> some View {
        VStack(spacing: 16) {
            alertIcon(for: alert.type)
            alertTitle(for: alert.title)
            alertMessage(alert.messages, customView: alert.customView)
            VStack(spacing: 16) {
                ForEach(alert.actions) { action in
                    alertAction(for: action)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 16)
        .padding(.top, 24)
        .background(Color.mullvadBackground)
        .cornerRadius(8)
    }

    @ViewBuilder
    private func alertIcon(for type: MullvadAlert.AlertType) -> some View {
        switch type {
        case .none:
            EmptyView()
        case .info:
            Image.mullvadIconInfo
                .resizable()
                .frame(width: 48, height: 48)
        case .warning:
            Image.mullvadIconAlert
                .resizable()
                .frame(width: 48, height: 48)
        case .error:
            Image.mullvadIconFail
                .resizable()
                .frame(width: 48, height: 48)
        }
    }

    @ViewBuilder
    private func alertTitle(for title: LocalizedStringKey?) -> some View {
        if let title {
            HStack {
                Text(title)
                    .font(.mullvadSmallSemiBold)
                    .foregroundStyle(Color.mullvadTextPrimary)
                Spacer()
            }
        }
    }

    @ViewBuilder
    private func alertMessage(_ messages: [LocalizedStringKey], customView: AnyView?) -> some View {
        ScrollView {
            VStack {
                ForEach(Array(messages.enumerated()), id: \.offset) { _, text in
                    HStack {
                        Text(text)
                            .font(.mullvadSmall)
                            .foregroundColor(.mullvadTextSecondary)
                        Spacer()
                    }
                }
                customView
            }
            .sizeOfView { size in
                scrollViewHeight = size.height
            }
        }
        .contentMargins(0, for: .scrollContent)
        .frame(maxHeight: scrollViewHeight)
    }

    @ViewBuilder
    private func alertAction(for action: MullvadAlert.Action) -> some View {
        MullvadButton(
            text: action.title,
            style: action.type,
            action: {
                Task {
                    loading = true
                    await action.handler()
                    loading = false
                }
            }
        )
        .accessibilityIdentifier(action.identifier)
    }
}

public struct InputAlertModifier: ViewModifier {
    @Binding public var alert: MullvadInputAlert?
    @State public var loading = false
    @State public var text = ""
    @State private var internalAlert: MullvadInputAlert?

    public func showWithoutAnimation() {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            internalAlert = alert
        }
    }

    public func body(content: Content) -> some View {
        content
            .fullScreenCover(item: $internalAlert) { alert in
                InputAlertContent(alert: alert) {
                    self.alert = nil
                }
            }
            .onChange(of: alert) {
                showWithoutAnimation()
            }
            .onAppear {
                showWithoutAnimation()
            }
    }
}

private struct InputAlertContent: View {
    let alert: MullvadInputAlert
    let dismiss: () -> Void

    @State private var text = ""
    @State private var loading = false
    @FocusState private var isFocused: Bool

    var body: some View {
        VStack {
            Spacer()
            VStack(alignment: .leading, spacing: 16) {
                Text(alert.title)
                    .font(.mullvadLarge)
                    .foregroundStyle(Color.mullvadTextPrimary)
                    .lineLimit(nil)
                    .fixedSize(horizontal: false, vertical: true)

                ConfigurableTextField(
                    placeholder: alert.placeholder,
                    text: $text,
                    isFocused: $isFocused,
                    borderStyle: .constant(.normal)
                )
                .onAppear {
                    isFocused = true
                }

                VStack(spacing: 16) {
                    MullvadButton(
                        text: alert.action.title,
                        style: alert.action.type,
                        action: {
                            Task {
                                loading = true
                                await alert.action.handler(text)
                                loading = false
                            }
                        }
                    )
                    .disabled(!(alert.validate?(text) ?? true))
                    .accessibilityIdentifier(alert.action.identifier)
                    MullvadButton(
                        text: alert.dismissButtonTitle,
                        style: .secondary,
                        action: { self.dismiss() }
                    )
                }
            }
            .padding()
            .background(Color.mullvadBackground)
            .cornerRadius(8)
            Spacer()
        }
        .onAppear {
            text = ""
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(.alertContainerView)
        .padding()
        .background(ClearBackgroundView())
    }
}

public struct SpinnerModifier: ViewModifier {
    public let isPresented: Bool
    @State private var isPresentedInternal: Bool
    public init(isPresented: Bool) {
        self.isPresented = isPresented
        self.isPresentedInternal = isPresented
    }
    public func body(content: Content) -> some View {
        content
            .fullScreenCover(isPresented: $isPresentedInternal) {
                VStack {
                    Spacer()
                    HStack {
                        Spacer()
                        ProgressView()
                            .progressViewStyle(MullvadProgressViewStyle())
                        Spacer()
                    }
                    Spacer()
                }
                .background(ClearBackgroundView())
            }
            .onChange(of: isPresented) {
                var transaction = Transaction()
                transaction.disablesAnimations = true
                withTransaction(transaction) {
                    isPresentedInternal = isPresented
                }
            }
    }
}

extension View {
    public func mullvadAlert(item: Binding<MullvadAlert?>) -> some View {
        modifier(AlertModifier(alert: item))
    }

    public func mullvadInputAlert(item: Binding<MullvadInputAlert?>) -> some View {
        modifier(InputAlertModifier(alert: item))
    }

    public func mullvadLoadingSpinner(isPresented: Bool) -> some View {
        modifier(
            SpinnerModifier(isPresented: isPresented)
        )
    }
}

#Preview {
    Text("Hello, World!")
        .mullvadAlert(
            item:
                .constant(
                    .init(
                        type: .warning,
                        title: "Title",
                        messages: ["Something needs to be done"],
                        actions: [
                            .init(
                                type: .destructivePrimary,
                                title: "Do it!",
                                handler: {}
                            ),
                            .init(
                                type: .secondary,
                                title: "Cancel",
                                handler: {}
                            ),
                        ]
                    )
                )
        )
}

#Preview("Input") {
    Text("Hello, World!")
        .mullvadInputAlert(
            item:
                .constant(
                    .init(
                        title: "Title",
                        placeholder: "Placeholder",
                        action: .init(
                            type: .primary,
                            title: "Do it!",
                            identifier: nil,
                            handler: { _ in }
                        ),
                        validate: nil,
                        dismissButtonTitle: "Cancel"
                    )
                )
        )
}

#Preview {
    Text("Hello, World!")
        .mullvadLoadingSpinner(isPresented: true)
}
