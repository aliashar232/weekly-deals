package ca.weeklydeals.app.ui.cover

import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.data.deals.DemoDeals

enum class CoverTab(val label: String, val symbol: DealsSymbol) {
    Home("Home", DealsSymbol.Home), Deals("Deals", DealsSymbol.Deals),
    Saved("Saved", DealsSymbol.Heart), Cart("Cart", DealsSymbol.Cart), Settings("Settings", DealsSymbol.Settings)
}

val demoProducts = DemoDeals.products

/** Generic category icons stand in for product photos; Amazon's photos are not used (backlog #53). */
internal fun categorySymbol(category: String): DealsSymbol = when (category) {
    "Produce" -> DealsSymbol.Produce
    "Dairy" -> DealsSymbol.Dairy
    "Bakery" -> DealsSymbol.Bakery
    "Holiday" -> DealsSymbol.Holiday
    "Baby" -> DealsSymbol.Baby
    "Electronics" -> DealsSymbol.Electronics
    else -> DealsSymbol.Deals
}
