// This Source Code Form is subject to the terms of the GPLv3 License.
// You can obtain a copy of the license at https://www.gnu.org/licenses/gpl-3.0.en.html.
//
// This file incorporates work covered by the following copyright and
// permission notice:
//
//   Copyright (c) Mullvad VPN AB. All rights reserved.
//
// SPDX-License-Identifier: GPL-3.0-only

import Foundation
import simd

extension GlobeView {
    private var minimumCameraDistance: Float { 1.2 }
    private var maximumCameraDistance: Float { 5.0 }

    struct GlobeFit {
        let rotation: simd_quatf
        let cameraDistance: Float
        let canShowAll: Bool
    }

    func fit(
        center: GeoPoint,
        minLatitudeSpan: Double,
        minLongitudeSpan: Double,
        viewSize: CGSize,
    ) -> GlobeFit {
        let halfLat = minLatitudeSpan / 2
        let halfLon = minLongitudeSpan / 2

        let north = min(
            90,
            center.latitude + halfLat
        )

        let south = max(
            -90,
            center.latitude - halfLat
        )

        let west =
            center.longitude - halfLon

        let east =
            center.longitude + halfLon

        let points = [
            GeoPoint(latitude: north, longitude: center.longitude),
            GeoPoint(latitude: south, longitude: center.longitude),

            GeoPoint(latitude: center.latitude, longitude: west),
            GeoPoint(latitude: center.latitude, longitude: east),

            GeoPoint(latitude: north, longitude: west),
            GeoPoint(latitude: north, longitude: east),
            GeoPoint(latitude: south, longitude: west),
            GeoPoint(latitude: south, longitude: east),
        ]

        let centerVector = unitVector(
            latitude: center.latitude,
            longitude: center.longitude
        )

        let distance = cameraDistanceThatFits(
            center: centerVector,
            points: points,
            viewSize: viewSize,
            globeRadius: 1,
            verticalFOVDegrees: 45,
            minimumDistance: minimumCameraDistance,
            maximumDistance: maximumCameraDistance
        )

        return GlobeFit(
            rotation: northUpRotation(
                latitude: center.latitude,
                longitude: center.longitude
            ),
            cameraDistance: distance,
            canShowAll: true
        )
    }

    func fit(
        points: [GeoPoint],
        viewSize: CGSize,
    ) -> GlobeFit {
        guard let centerVector = sphericalCenter(of: points) else {
            return GlobeFit(
                rotation: simd_quatf(),
                cameraDistance: minimumCameraDistance,
                canShowAll: true
            )
        }

        let center = coordinate(
            from: centerVector
        )

        let radius = angularRadius(
            center: centerVector,
            points: points
        )

        let distance = cameraDistanceThatFits(
            center: centerVector,
            points: points,
            viewSize: viewSize,
            globeRadius: 1,
            verticalFOVDegrees: 45,
            minimumDistance: minimumCameraDistance,
            maximumDistance: maximumCameraDistance
        )

        return GlobeFit(
            rotation: northUpRotation(
                latitude: center.latitude,
                longitude: center.longitude
            ),
            cameraDistance: distance,
            canShowAll: radius <= .pi / 2
        )
    }

    private func cameraDistanceThatFits(
        center: SIMD3<Double>,
        points: [GeoPoint],
        viewSize: CGSize,
        padding: CGFloat = 96,
        globeRadius: Float,
        verticalFOVDegrees: Float,
        minimumDistance: Float,
        maximumDistance: Float
    ) -> Float {
        guard
            !points.isEmpty,
            viewSize.width > 0,
            viewSize.height > 0
        else {
            return minimumDistance
        }

        let centerCoordinate = coordinate(from: center)

        let lat = centerCoordinate.latitude * .pi / 180
        let lon = centerCoordinate.longitude * .pi / 180

        let north = simd_normalize(
            SIMD3<Double>(
                -sin(lat) * sin(lon),
                cos(lat),
                -sin(lat) * cos(lon)
            )
        )

        let east = simd_normalize(
            simd_cross(north, center)
        )

        var maxX = 0.0
        var maxY = 0.0

        for point in points {
            let p = unitVector(
                latitude: point.latitude,
                longitude: point.longitude
            )

            maxX = max(
                maxX,
                abs(simd_dot(p, east))
            )

            maxY = max(
                maxY,
                abs(simd_dot(p, north))
            )
        }

        let halfWidth =
            Float(maxX) * globeRadius

        let halfHeight =
            Float(maxY) * globeRadius

        // Full viewport dimensions.
        let width = Float(viewSize.width)
        let height = Float(viewSize.height)

        // Usable viewport after padding.
        let usableWidth = Float(
            max(1, viewSize.width - padding * 2)
        )

        let usableHeight = Float(
            max(1, viewSize.height - padding * 2)
        )

        let verticalFOV =
            verticalFOVDegrees * .pi / 180

        let aspect = width / height

        // Full frustum half-angle tangents.
        let tanVertical =
            tan(verticalFOV / 2)

        let tanHorizontal =
            tanVertical * aspect

        // Shrink each axis independently for padding.
        let usableTanVertical =
            tanVertical * (usableHeight / height)

        let usableTanHorizontal =
            tanHorizontal * (usableWidth / width)

        let distanceForHeight =
            halfHeight / usableTanVertical

        let distanceForWidth =
            halfWidth / usableTanHorizontal

        let distance =
            globeRadius
            + max(
                distanceForHeight,
                distanceForWidth
            )

        return min(
            maximumDistance,
            max(minimumDistance, distance)
        )
    }

    // MARK: Rotation
    private func northUpRotation(
        latitude: Double,
        longitude: Double
    ) -> simd_quatf {
        let lat = Float(latitude * .pi / 180)
        let lon = Float(longitude * .pi / 180)

        // Position of the coordinate on a unit sphere.
        let surfaceNormal = normalize(
            SIMD3<Float>(
                cos(lat) * sin(lon),
                sin(lat),
                cos(lat) * cos(lon)
            ))

        // Direction toward geographic north along the sphere.
        let north = normalize(
            SIMD3<Float>(
                -sin(lat) * sin(lon),
                cos(lat),
                -sin(lat) * cos(lon)
            ))

        // East completes the local coordinate frame.
        let east = normalize(cross(north, surfaceNormal))

        // We want:
        // surfaceNormal -> +Z (toward viewer)
        // north         -> +Y
        // east          -> +X

        let basis = simd_float3x3(
            columns: (
                east,
                north,
                surfaceNormal
            )
        )

        // basis maps local globe directions into world space,
        // so invert it to rotate the globe into our desired orientation.
        return simd_quatf(basis.transpose)
    }

    private func unitVector(
        latitude: Double,
        longitude: Double
    ) -> SIMD3<Double> {
        let lat = latitude * .pi / 180
        let lon = longitude * .pi / 180

        return SIMD3(
            cos(lat) * sin(lon),
            sin(lat),
            cos(lat) * cos(lon)
        )
    }

    private func sphericalCenter(
        of points: [GeoPoint]
    ) -> SIMD3<Double>? {

        guard !points.isEmpty else {
            return nil
        }

        let sum = points.reduce(SIMD3<Double>.zero) {
            $0
                + unitVector(
                    latitude: $1.latitude,
                    longitude: $1.longitude
                )
        }

        let length = simd_length(sum)

        guard length > 0.000001 else {
            return nil
        }

        return sum / length
    }

    private func angularRadius(
        center: SIMD3<Double>,
        points: [GeoPoint]
    ) -> Double {

        points
            .map {
                let p = unitVector(
                    latitude: $0.latitude,
                    longitude: $0.longitude
                )

                let d = max(
                    -1.0,
                    min(1.0, simd_dot(center, p))
                )

                return acos(d)
            }
            .max() ?? 0
    }

    private func coordinate(
        from vector: SIMD3<Double>
    ) -> GeoPoint {

        let v = simd_normalize(vector)

        let latitude = asin(v.y)
        let longitude = atan2(v.x, v.z)

        return GeoPoint(
            latitude: latitude * 180 / .pi,
            longitude: longitude * 180 / .pi
        )
    }
}
