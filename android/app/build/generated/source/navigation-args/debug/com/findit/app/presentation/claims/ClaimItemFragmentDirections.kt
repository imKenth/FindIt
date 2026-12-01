package com.findit.app.presentation.claims

import androidx.navigation.ActionOnlyNavDirections
import androidx.navigation.NavDirections
import com.findit.app.NavGraphDirections
import com.findit.app.R

public class ClaimItemFragmentDirections private constructor() {
  public companion object {
    public fun actionClaimItemFragmentToChatFragment(): NavDirections =
        ActionOnlyNavDirections(R.id.action_claimItemFragment_to_chatFragment)

    public fun actionGlobalHome(): NavDirections = NavGraphDirections.actionGlobalHome()

    public fun actionGlobalSearch(): NavDirections = NavGraphDirections.actionGlobalSearch()

    public fun actionGlobalReportType(): NavDirections = NavGraphDirections.actionGlobalReportType()

    public fun actionGlobalMyReports(): NavDirections = NavGraphDirections.actionGlobalMyReports()

    public fun actionGlobalNotifications(): NavDirections =
        NavGraphDirections.actionGlobalNotifications()

    public fun actionGlobalProfile(): NavDirections = NavGraphDirections.actionGlobalProfile()
  }
}
