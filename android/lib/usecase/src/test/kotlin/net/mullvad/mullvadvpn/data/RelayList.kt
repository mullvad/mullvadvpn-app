package net.mullvad.mullvadvpn.data

import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.LatLong
import net.mullvad.mullvadvpn.lib.model.Ownership
import net.mullvad.mullvadvpn.lib.model.ProviderId
import net.mullvad.mullvadvpn.lib.model.RelayItem

val activeRelays =
    listOf(
        RelayItem.Location.Relay(
            id =
                GeoLocationId.Hostname(
                    city = GeoLocationId.City(GeoLocationId.Country("SE"), "gbg"),
                    code = "se-got-wg-001",
                ),
            active = true,
            latLong = LatLong(0f, 0f),
            ownership = Ownership.MullvadOwned,
            provider = ProviderId("Mullvad"),
            daita = true,
            quic = null,
            lwo = true,
            cityName = "Gothenburg",
            countryName = "Sweden",
        ),
        RelayItem.Location.Relay(
            id =
                GeoLocationId.Hostname(
                    city = GeoLocationId.City(GeoLocationId.Country("SE"), "gbg"),
                    code = "se-got-wg-002",
                ),
            active = true,
            latLong = LatLong(0f, 0f),
            ownership = Ownership.MullvadOwned,
            provider = ProviderId("31137"),
            daita = true,
            quic = null,
            lwo = true,
            cityName = "Gothenburg",
            countryName = "Sweden",
        ),
        RelayItem.Location.Relay(
            id =
                GeoLocationId.Hostname(
                    city = GeoLocationId.City(GeoLocationId.Country("SE"), "gbg"),
                    code = "se-got-wg-003",
                ),
            active = true,
            latLong = LatLong(0f, 0f),
            ownership = Ownership.Rented,
            provider = ProviderId("Renters"),
            daita = true,
            quic = null,
            lwo = true,
            cityName = "Gothenburg",
            countryName = "Sweden",
        ),
    )

val inActiveRelays =
    listOf(
        RelayItem.Location.Relay(
            id =
                GeoLocationId.Hostname(
                    city = GeoLocationId.City(GeoLocationId.Country("SE"), "gbg"),
                    code = "se-got-wg-004",
                ),
            active = false,
            latLong = LatLong(0f, 0f),
            ownership = Ownership.MullvadOwned,
            provider = ProviderId("Mullvad"),
            daita = true,
            quic = null,
            lwo = true,
            cityName = "Gothenburg",
            countryName = "Sweden",
        ),
    )

val cities =
    listOf(
        RelayItem.Location.City(
            id = GeoLocationId.City(GeoLocationId.Country("SE"), "gbg"),
            name = "Gothenburg",
            latLong = LatLong(0f, 0f),
            countryName = "Sweden",
            relays = activeRelays + inActiveRelays,
        ),
    )

val countries =
    listOf(
        RelayItem.Location.Country(
            id = GeoLocationId.Country("SE"),
            name = "Sweden",
            cities = cities,
        ),
    )
