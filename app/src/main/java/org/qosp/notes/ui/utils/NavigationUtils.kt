package org.qosp.notes.ui.utils

import android.os.Bundle
import androidx.annotation.IdRes
import androidx.navigation.NavController
import androidx.navigation.NavDirections
import androidx.navigation.NavOptions
import androidx.navigation.Navigator

/**
 * Calling [NavController].navigate() multiple times quickly can result into crashes.
 * This method checks the current destination first to see if it can navigate safely to the given destination.
 */
fun NavController.navigateSafely(
    navDirections: NavDirections,
    navigatorExtras: Navigator.Extras? = null,
) {

    val action =
        currentDestination?.getAction(navDirections.actionId) ?: graph.getAction(navDirections.actionId) ?: return

    if (currentDestination?.id != action.destinationId) {
        if (navigatorExtras != null) return navigate(navDirections, navigatorExtras)
        navigate(navDirections)
    }
}

fun NavController.navigateSafely(
    @IdRes id: Int,
    args: Bundle? = null,
    navOptions: NavOptions? = null,
    navigatorExtras: Navigator.Extras? = null,
) {
    navigate(id, args, navOptions, navigatorExtras)
}

/**
 * Navigate to a top-level destination without growing the back stack.
 *
 * Dock and drawer used plain [navigate], so Note → Tags → Note left Tags under
 * Note: pressing back from the home screen re-entered Tags. Popping to the
 * start destination plus `singleTop` keeps exactly one page above home, which
 * is what a bottom bar or a drawer is expected to do.
 */
fun NavController.navigateTopLevel(@IdRes id: Int, args: Bundle? = null, singleTop: Boolean = true) {
    val start = graph.startDestinationId
    val options = NavOptions.Builder()
        .setPopUpTo(start, false)
        .setLaunchSingleTop(singleTop)
        .build()
    navigate(id, args, options)
}
