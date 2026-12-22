package net.mullvad.mullvadvpn.feature.applisting.impl

import android.content.res.Resources
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.feature.applisting.api.AppListingTarget
import net.mullvad.mullvadvpn.feature.applisting.api.ResolveAppListingUseCase
import net.mullvad.mullvadvpn.lib.di.IsPlayBuild
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.ui.resource.R

@Inject
@SingleIn(UiScope::class)
@ContributesBinding(UiScope::class)
class ResolveAppListingUseCaseImpl(
    private val resources: Resources,
    private val packageName: PackageName,
    @IsPlayBuild private val isPlayBuild: Boolean,
    private val installSourceProvider: InstallSourceProvider,
) : ResolveAppListingUseCase {
    override fun invoke(): AppListingTarget =
        if (isPlayBuild || installSourceProvider.isInstalledFromStore()) {
            AppListingTarget(
                listingUri = resources.getString(R.string.market_uri, packageName.value),
                errorMessage = resources.getString(R.string.uri_market_app_not_found),
            )
        } else {
            AppListingTarget(
                listingUri = resources.getString(R.string.download_url),
                errorMessage = resources.getString(R.string.uri_browser_app_not_found),
            )
        }
}
