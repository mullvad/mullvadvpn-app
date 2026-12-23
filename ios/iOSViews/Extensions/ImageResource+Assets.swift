//
//  ImageResource+Assets.swift
//  iOSViews
//
//  Copyright © 2026 Mullvad VPN AB. All rights reserved.
//

import DeveloperToolsSupport

/// Image resources for the assets in `MullvadVPN/Supporting Files/Assets.xcassets`.
///
/// Xcode only generates asset symbols for the target that compiles the asset catalog (the app),
/// so the symbols used by this framework are declared by hand and resolved from the main bundle.
/// Keep this list in sync with the asset catalog.
extension ImageResource {
    public static let automaticMultihopBanner = ImageResource(name: "AutomaticMultihopBanner", bundle: .main)
    public static let checkboxSelected = ImageResource(name: "CheckboxSelected", bundle: .main)
    public static let checkboxUnselected = ImageResource(name: "CheckboxUnselected", bundle: .main)
    public static let daitaOffIllustration = ImageResource(name: "DaitaOffIllustration", bundle: .main)
    public static let daitaOnIllustration = ImageResource(name: "DaitaOnIllustration", bundle: .main)
    public static let dangerButton = ImageResource(name: "DangerButton", bundle: .main)
    public static let defaultButton = ImageResource(name: "DefaultButton", bundle: .main)
    public static let ianBugIllustration = ImageResource(name: "IANBugIllustration", bundle: .main)
    public static let ianOffIllustration = ImageResource(name: "IANOffIllustration", bundle: .main)
    public static let ianOnIllustration = ImageResource(name: "IANOnIllustration", bundle: .main)
    public static let ianSolutionIllustration = ImageResource(name: "IANSolutionIllustration", bundle: .main)
    public static let iconAccount = ImageResource(name: "IconAccount", bundle: .main)
    public static let iconAdd = ImageResource(name: "IconAdd", bundle: .main)
    public static let iconAlert = ImageResource(name: "IconAlert", bundle: .main)
    public static let iconArrow = ImageResource(name: "IconArrow", bundle: .main)
    public static let iconBack = ImageResource(name: "IconBack", bundle: .main)
    public static let iconBackTransitionMask = ImageResource(name: "IconBackTransitionMask", bundle: .main)
    public static let iconChevron = ImageResource(name: "IconChevron", bundle: .main)
    public static let iconChevronDown = ImageResource(name: "IconChevronDown", bundle: .main)
    public static let iconChevronUp = ImageResource(name: "IconChevronUp", bundle: .main)
    public static let iconClose = ImageResource(name: "IconClose", bundle: .main)
    public static let iconCopy = ImageResource(name: "IconCopy", bundle: .main)
    public static let iconCross = ImageResource(name: "IconCross", bundle: .main)
    public static let iconDelete = ImageResource(name: "IconDelete", bundle: .main)
    public static let iconDisableRecents = ImageResource(name: "IconDisableRecents", bundle: .main)
    public static let iconEdit = ImageResource(name: "IconEdit", bundle: .main)
    public static let iconEnableRecents = ImageResource(name: "IconEnableRecents", bundle: .main)
    public static let iconError = ImageResource(name: "IconError", bundle: .main)
    public static let iconExtlink = ImageResource(name: "IconExtlink", bundle: .main)
    public static let iconFail = ImageResource(name: "IconFail", bundle: .main)
    public static let iconFilter = ImageResource(name: "IconFilter", bundle: .main)
    public static let iconFilterCutout = ImageResource(name: "IconFilterCutout", bundle: .main)
    public static let iconFilterCutoutDisabled = ImageResource(name: "IconFilterCutoutDisabled", bundle: .main)
    public static let iconFilterDisabled = ImageResource(name: "IconFilterDisabled", bundle: .main)
    public static let iconInfo = ImageResource(name: "IconInfo", bundle: .main)
    public static let iconInternet = ImageResource(name: "IconInternet", bundle: .main)
    public static let iconLocation = ImageResource(name: "IconLocation", bundle: .main)
    public static let iconMultihopAlways = ImageResource(name: "IconMultihopAlways", bundle: .main)
    public static let iconMultihopNever = ImageResource(name: "IconMultihopNever", bundle: .main)
    public static let iconMultihopWhenNeeded = ImageResource(name: "IconMultihopWhenNeeded", bundle: .main)
    public static let iconObscure = ImageResource(name: "IconObscure", bundle: .main)
    public static let iconReload = ImageResource(name: "IconReload", bundle: .main)
    public static let iconSearch = ImageResource(name: "IconSearch", bundle: .main)
    public static let iconServer = ImageResource(name: "IconServer", bundle: .main)
    public static let iconSettings = ImageResource(name: "IconSettings", bundle: .main)
    public static let iconSettingsError = ImageResource(name: "IconSettingsError", bundle: .main)
    public static let iconSettingsWarning = ImageResource(name: "IconSettingsWarning", bundle: .main)
    public static let iconSmartphone = ImageResource(name: "IconSmartphone", bundle: .main)
    public static let iconSpinner = ImageResource(name: "IconSpinner", bundle: .main)
    public static let iconStateIssue = ImageResource(name: "IconStateIssue", bundle: .main)
    public static let iconStateOffline = ImageResource(name: "IconStateOffline", bundle: .main)
    public static let iconStateOnline = ImageResource(name: "IconStateOnline", bundle: .main)
    public static let iconSuccess = ImageResource(name: "IconSuccess", bundle: .main)
    public static let iconTick = ImageResource(name: "IconTick", bundle: .main)
    public static let iconUnobscure = ImageResource(name: "IconUnobscure", bundle: .main)
    public static let iconWarning = ImageResource(name: "IconWarning", bundle: .main)
    public static let locationMarkerSecure = ImageResource(name: "LocationMarkerSecure", bundle: .main)
    public static let locationMarkerUnsecure = ImageResource(name: "LocationMarkerUnsecure", bundle: .main)
    public static let logo = ImageResource(name: "Logo", bundle: .main)
    public static let logoIcon = ImageResource(name: "LogoIcon", bundle: .main)
    public static let multihopIllustrationAlways = ImageResource(name: "MultihopIllustrationAlways", bundle: .main)
    public static let multihopIllustrationGeneral = ImageResource(name: "MultihopIllustrationGeneral", bundle: .main)
    public static let multihopIllustrationNever = ImageResource(name: "MultihopIllustrationNever", bundle: .main)
    public static let multihopIllustrationWhenNeeded = ImageResource(
        name: "MultihopIllustrationWhenNeeded", bundle: .main)
    public static let successButton = ImageResource(name: "SuccessButton", bundle: .main)
    public static let translucentDangerButton = ImageResource(name: "TranslucentDangerButton", bundle: .main)
    public static let translucentDangerSplitLeftButton = ImageResource(
        name: "TranslucentDangerSplitLeftButton", bundle: .main)
    public static let translucentDangerSplitRightButton = ImageResource(
        name: "TranslucentDangerSplitRightButton", bundle: .main)
    public static let translucentNeutralButton = ImageResource(name: "TranslucentNeutralButton", bundle: .main)
    public static let uniqueFilterBanner = ImageResource(name: "UniqueFilterBanner", bundle: .main)
}
