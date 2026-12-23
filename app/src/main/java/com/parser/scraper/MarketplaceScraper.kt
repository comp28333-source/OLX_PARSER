package com.parser.scraper

import com.parser.model.GlobalSettings
import com.parser.model.Listing
import com.parser.model.LocationScope
import com.parser.model.SearchProfile

interface MarketplaceScraper {
    suspend fun scrape(
        profile: SearchProfile,
        scope: LocationScope,
        settings: GlobalSettings,
        onLog: (String) -> Unit
    ): List<Listing>
}
