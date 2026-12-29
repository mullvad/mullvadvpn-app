// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import RealityKit
import SwiftUI

extension GlobeView {
    func updatePins() {
        let animationDuration = 0.25
        guard let pinContainer else { return }
        let wantedIDs = Set(
            locationPins.map { $0.id }
        )

        // Remove pins that no longer exist.
        var pinsToRemove: [Entity] = []
        for pin in pinContainer.children {
            if !wantedIDs.contains(pin.name) {
                pinsToRemove.append(pin)
            }
        }
        pinsToRemove.forEach { pin in
            if #available(iOS 26.0, *) {
                Entity.animate(.easeOut(duration: animationDuration)) {
                    pin.components.set(
                        OpacityComponent(opacity: 0)
                    )
                } completion: {
                    pin.removeFromParent()
                }
            } else {
                pin.removeFromParent()
            }
        }

        // Add or update pins.
        for pin in locationPins {
            let name = pin.id

            if let pinEntity = pinContainer.findEntity(named: name) {
                updatePinPosition(
                    pinEntity,
                    for: pin.geoPoint
                )
            } else {
                guard
                    let pinEntity = try? makePinEntity(
                        image: pin.image
                    )
                else {
                    return
                }
                if #available(iOS 26.0, *) {
                    pinEntity.components.set(
                        OpacityComponent(opacity: 0)
                    )
                }
                pinEntity.name = name
                pinContainer.addChild(pinEntity)

                // Animate to full opacity
                if #available(iOS 26.0, *) {
                    Entity.animate(.easeIn(duration: animationDuration)) {
                        pinEntity.components[
                            OpacityComponent.self
                        ]?.opacity = 1.0
                    }
                }

                updatePinPosition(
                    pinEntity,
                    for: pin.geoPoint
                )
            }
        }
    }

    private func updatePinPosition(
        _ pin: Entity,
        for point: GeoPoint
    ) {
        guard let globe else { return }
        let position = positionOnGlobe(
            latitude: point.latitude,
            longitude: point.longitude,
        )

        let normal = normalize(position)

        pin.position =
            position + normal * 0.01

        pin.orientation = simd_quatf(
            from: SIMD3<Float>(0, 0, 1),
            to: normal
        )
        pin.scale = 1 / globe.scale
    }

    @MainActor
    private func makePinEntity(
        image: Image,
        size: CGFloat = 128
    ) throws -> ModelEntity {
        let renderer = ImageRenderer(
            content:
                image
                .resizable()
                .scaledToFit()
                .frame(width: size, height: size)
        )

        guard
            let uiImage = renderer.uiImage,
            let cgImage = uiImage.cgImage
        else {
            throw PinError.renderFailed
        }

        let texture = try TextureResource(
            image: cgImage,
            options: .init(semantic: .color)
        )

        var material = UnlitMaterial()
        material.color = .init(tint: .white, texture: .init(texture))

        material.blending = .transparent(opacity: 1.0)

        return ModelEntity(
            mesh: .generatePlane(
                width: 0.02,
                height: 0.02
            ),
            materials: [material]
        )
    }

    enum PinError: Error {
        case renderFailed
    }

    private func positionOnGlobe(
        latitude: Double,
        longitude: Double,
    ) -> SIMD3<Float> {
        let globeRadius: Float = 1

        let lat = Float(latitude * .pi / 180)
        let lon = Float(longitude * .pi / 180)

        return SIMD3(
            globeRadius * cos(lat) * sin(lon),
            globeRadius * sin(lat),
            globeRadius * cos(lat) * cos(lon)
        )
    }
}
