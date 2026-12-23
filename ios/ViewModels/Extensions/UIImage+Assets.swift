// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import UIKit

extension UIImage {
    public enum Buttons {
        static var account: UIImage {
            UIImage(named: "IconAccount")!
        }

        public static var alert: UIImage {
            UIImage(named: "IconAlert")!
        }

        public static var info: UIImage {
            UIImage(named: "IconInfo")!
        }

        static var settings: UIImage {
            UIImage(named: "IconSettings")!
        }

        static var settingsPartial: UIImage {
            UIImage(named: "IconSettingsPartial")!
        }

        public static var back: UIImage {
            UIImage(named: "IconBack")!
        }

        static var copy: UIImage {
            UIImage(named: "IconCopy")!
        }

        static var hide: UIImage {
            UIImage(named: "IconObscure")!
        }

        static var reload: UIImage {
            UIImage(named: "IconReload")!
        }

        static var rightArrow: UIImage {
            UIImage(named: "IconArrow")!
        }

        static var show: UIImage {
            UIImage(named: "IconUnobscure")!
        }

        // The close button, which we consume in two sizes, both of which come from the same asset.

        public static var closeSmall: UIImage {
            UIImage(named: "IconClose")!
                .resized(to: CGSize(width: 18, height: 18))
        }

        public static var close: UIImage {
            UIImage(named: "IconClose")!
                .resized(to: CGSize(width: 24, height: 24))
        }
    }

    public enum CellDecoration {
        public static var chevronRight: UIImage {
            UIImage(named: "IconChevron")!
        }

        static var chevronDown: UIImage {
            UIImage(named: "IconChevronDown")!
        }

        static var chevronUp: UIImage {
            UIImage(named: "IconChevronUp")!
        }

        public static var externalLink: UIImage {
            UIImage(named: "IconExtlink")!
        }

        public static var tick: UIImage {
            UIImage(named: "IconTick")!
        }
    }

    public enum Status {
        public static var failure: UIImage { UIImage(named: "IconFail")! }
        public static var success: UIImage { UIImage(named: "IconSuccess")! }
    }

    public enum Multihop {
        public static var whenNeeded: UIImage {
            UIImage(named: "IconMultihopWhenNeeded")!
        }
    }

    // miscellaneous images
    public static var spinner: UIImage {
        UIImage(named: "IconSpinner")!
    }

    public static var tick: UIImage {
        UIImage(named: "IconTick")!
    }

    public static var iconExtLink: UIImage {
        UIImage(named: "IconExtlink")!
    }

    public static var checkboxSelected: UIImage {
        UIImage(named: "CheckboxSelected")!
    }

    public static var checkboxUnselected: UIImage {
        UIImage(named: "CheckboxUnselected")!
    }

    static var stateOnline: UIImage {
        UIImage(named: "IconStateOnline")!
    }

    static var stateOffline: UIImage {
        UIImage(named: "IconStateOffline")!
    }

    public static var stateIssue: UIImage {
        UIImage(named: "IconStateIssue")!
    }

    static var cross: UIImage {
        UIImage(named: "IconCross")!
    }
}
