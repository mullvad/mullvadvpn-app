// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Logging
import RealityKit
import SwiftUI

struct GeoPoint: Hashable {
    let latitude: Double
    let longitude: Double
}

struct LocationPin: Hashable {
    var id: String
    let geoPoint: GeoPoint
    let image: Image

    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
    }
}

enum GlobeTarget: Equatable {
    case none
    /// The view tries to fit all points into the view port.
    case points([GeoPoint])
    /// The view tries to fit the lat and long span into the viewport
    /// `minLongitudeSpan` is 0 by default since longitudes cover less distance the further away they
    /// are from the equator. That leads to different zoom levels.
    /// Better to only use `minLatitudeSpan` for zoom.
    case region(
        center: GeoPoint,
        minLatitudeSpan: Double,
        minLongitudeSpan: Double = 0
    )
}

struct GlobeView: View {
    let target: GlobeTarget
    let locationPins: Set<LocationPin>
    private let logger = Logger(label: "GlobeView")
    @State var globe: Entity? = nil
    @State private var camera: Entity? = nil
    @State var pinContainer: Entity? = nil
    @State private var viewSize: CGSize? = nil
    @Environment(\.accessibilityReduceMotion) var reduceMotion

    private let fov: Float = 90
    var body: some View {
        RealityView { content in
            do {
                // Globe
                let globe = try await Entity(named: "globe")
                self.globe = globe

                // Pins
                let pinContainer = Entity()
                pinContainer.name = "pinContainer"
                globe.addChild(pinContainer)
                self.pinContainer = pinContainer

                // Camera
                let camera = Entity()
                camera.name = "camera"
                camera.components.set(
                    PerspectiveCameraComponent(
                        near: 0.01,
                        far: 100,
                        fieldOfViewInDegrees: fov
                    )
                )

                camera.position = [0, 0, 2]

                camera.look(
                    at: .zero,
                    from: camera.position,
                    relativeTo: nil
                )
                self.camera = camera

                // Root
                let root = Entity()
                root.addChild(globe)
                root.addChild(camera)
                content.add(root)

                updatePins()
            } catch {
                logger.error("Failed to load globe resource file \(error)")
            }
        } update: { content in
            updatePins()
        }
        .sizeOfView { viewSize = $0 }
        .onChange(of: target) {
            goToTarget(animated: true)
        }
        .onChange(of: viewSize) {
            goToTarget(animated: true)
        }
        // Set view port when all components are initialized
        .onChange(of: [camera, globe]) { oldValue, _ in
            if oldValue[0] == nil || oldValue[1] == nil {
                goToTarget(animated: false)
            }
        }
    }

    private func goToTarget(animated: Bool) {
        guard let globe,
            let viewSize,
            let camera
        else { return }
        let fitResult: GlobeFit

        switch target {
        case .none:
            let gothenburgCoordinates = GeoPoint(latitude: 57.70716, longitude: 11.96679)
            fitResult = fit(
                center: gothenburgCoordinates,
                minLatitudeSpan: 40,
                minLongitudeSpan: 0,
                viewSize: viewSize,
                fov: fov
            )
        case .points(let points):
            fitResult = fit(
                points: points,
                viewSize: viewSize,
                fov: fov
            )

        case .region(
            let center,
            let minLatitudeSpan,
            let minLongitudeSpan
        ):
            fitResult = fit(
                center: center,
                minLatitudeSpan: minLatitudeSpan,
                minLongitudeSpan: minLongitudeSpan,
                viewSize: viewSize,
                fov: fov
            )
        }

        var newGlobetransform = globe.transform
        newGlobetransform.rotation = fitResult.rotation
        let oldGlobeAngle = globe.transform.rotation
        var newCameraTransform = camera.transform
        newCameraTransform.translation = [0, 0, fitResult.cameraDistance]

        let animationDuration = 1.5
        if reduceMotion || !animated {
            globe.transform = newGlobetransform
            camera.transform = newCameraTransform
        } else {
            if #available(iOS 26.0, *) {
                Entity.animate(.easeInOut(duration: animationDuration)) {
                    globe.transform = newGlobetransform
                }

                /// 0 = same place facing the viewer, 1 = opposite side of the globe
                func normalizedDistance(
                    _ q1: simd_quatf, _ q2: simd_quatf
                ) -> Float {
                    let p1 = q1.conjugate.act(camera.position)
                    let p2 = q2.conjugate.act(camera.position)
                    return atan2(simd_length(simd_cross(p1, p2)), simd_dot(p1, p2)) / .pi
                }

                let travelDistance = normalizedDistance(
                    oldGlobeAngle,
                    fitResult.rotation
                )

                // only zoom out and in if zoom out level is further away than current distance
                let currentCameraDistance = camera.transform.translation.z
                let zoomOutCameraDistance = fitResult.cameraDistance * (1 + travelDistance)
                if currentCameraDistance < zoomOutCameraDistance {
                    Entity.animate(.easeInOut(duration: animationDuration / 2)) {
                        camera.position = [
                            0,
                            0,
                            zoomOutCameraDistance,
                        ]
                    } completion: {
                        Entity.animate(.easeInOut(duration: animationDuration / 2)) {
                            camera.transform = newCameraTransform
                        }
                    }
                } else {
                    Entity.animate(.easeInOut(duration: animationDuration)) {
                        camera.transform = newCameraTransform
                    }
                }

            } else {
                globe.move(to: newGlobetransform, relativeTo: nil, duration: animationDuration)
                camera.move(to: newCameraTransform, relativeTo: nil, duration: animationDuration)
            }
        }
    }
}

#Preview {
    @Previewable @State var span: Double = 1
    @Previewable @State var globeTarget: GlobeTarget = .region(
        center: .init(latitude: 51, longitude: 11),
        minLatitudeSpan: 30,
        minLongitudeSpan: 30
    )
    var locationPins: Set<LocationPin> {
        switch globeTarget {
        case .none: []
        case .points(let points):
            Set(
                points.map {
                    LocationPin(
                        id: UUID().uuidString,
                        geoPoint: $0,
                        image: Image.mullvadLocationMarkerSecure
                    )
                }
            )
        case .region(let center, _, _):
            [
                LocationPin(
                    id: UUID().uuidString,
                    geoPoint: center,
                    image: Image.mullvadLocationMarkerSecure)
            ]
        }
    }
    GlobeView(target: globeTarget, locationPins: locationPins)
    Button("Random location") {
        globeTarget =
            .region(
                center: .init(latitude: .random(in: -90...90), longitude: .random(in: -90...90)),
                minLatitudeSpan: 2,
                minLongitudeSpan: 0
            )
    }
    Button("Add random location") {
        var points: [GeoPoint] =
            switch globeTarget {
            case .points(let points):
                points
            case .region(let center, _, _):
                [center]
            case .none: []
            }
        points.append(.init(latitude: .random(in: -90...90), longitude: .random(in: -90...90)))
        globeTarget = .points(points)
    }
    Button("Add two locations") {
        globeTarget =
            .points(
                [
                    .init(latitude: 51, longitude: 11),
                    .init(latitude: 35, longitude: -11),
                ]
            )
    }
    Button("Clear") {
        globeTarget = .none
    }
    Text("\(span)")
    Slider(value: $span, in: 0...180)
        .onChange(of: span) {
            let gothenburgCoordinates = GeoPoint(latitude: 57.70716, longitude: 11.96679)
            globeTarget =
                GlobeTarget
                .region(center: gothenburgCoordinates, minLatitudeSpan: span, minLongitudeSpan: 0)
        }
}
