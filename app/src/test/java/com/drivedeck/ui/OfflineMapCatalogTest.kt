package com.drivedeck.ui

import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapCatalogTest {
    @Test
    fun allPresetAreasFitWithinDownloadLimit() {
        OfflineMapCatalog.areas.forEach { area ->
            val tileCount = OfflineMapCatalog.estimatedTileCount(area)
            assertTrue("${area.id} should have tiles", tileCount > 0)
            assertTrue("${area.id} exceeds the safe tile limit", tileCount <= OfflineMapCatalog.MAX_TILES)
        }
    }
}
