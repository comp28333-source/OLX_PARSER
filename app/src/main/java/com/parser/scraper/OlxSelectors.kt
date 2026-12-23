package com.parser.scraper

object OlxSelectors {
    val cardContainers = listOf("div[data-cy=l-card]", "div[data-testid=l-card]", "li[data-cy=l-card]")
    val titleSelectors = listOf("[data-cy=ad-card-title] h4", "[data-cy=ad-card-title] h6", "[data-cy=ad-card-title]", "h4", "h6")
    val linkSelectors = listOf("a[data-cy=listing-ad-title]", "[data-cy=ad-card-title] a", "a[href*=/d/obyavlenie/]", "a[href*=/d/]")
    val priceSelectors = listOf("p[data-testid=ad-price]", "[data-testid=ad-price]", "[data-cy=ad-price]")
    val locationDateSelectors = listOf("p[data-testid=location-date]", "[data-testid=location-date]")
    val detailDescriptionSelectors = listOf("div[data-cy=ad_description] div", "div[data-testid=ad-description]", "div[data-cy=ad_description]")
}
