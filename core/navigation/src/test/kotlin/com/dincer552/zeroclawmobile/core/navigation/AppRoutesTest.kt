package com.dincer552.zeroclawmobile.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRoutesTest {
    @Test
    fun routesAreUniqueAndEveryPrimaryDestinationIsNavigable() {
        assertEquals(AppRoutes.allRoutes.size, AppRoutes.allRoutes.toSet().size)
        assertTrue(AppRoutes.allRoutes.containsAll(PrimaryNavigationItems.map(NavigationItem::route)))
    }
}
