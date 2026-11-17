package ca.weeklydeals.app.ui.cover

import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.data.deals.DemoDeals

enum class CoverTab(val label: String, val symbol: DealsSymbol) {
    Home("Home", DealsSymbol.Home), Deals("Deals", DealsSymbol.Deals),
    Saved("Saved", DealsSymbol.Heart), Cart("Cart", DealsSymbol.Cart), Settings("Settings", DealsSymbol.Settings)
}

val demoProducts = DemoDeals.products

/** Fallback symbols while an Amazon product photo is unavailable. */
internal fun categorySymbol(category: String): DealsSymbol = when (category) {
    "Pantry" -> DealsSymbol.Bakery
    "Drinks" -> DealsSymbol.Dairy
    "Home & Kitchen" -> DealsSymbol.Home
    "Household" -> DealsSymbol.All
    "Produce" -> DealsSymbol.Produce
    "Dairy" -> DealsSymbol.Dairy
    "Bakery" -> DealsSymbol.Bakery
    "Holiday" -> DealsSymbol.Holiday
    "Baby" -> DealsSymbol.Baby
    "Electronics" -> DealsSymbol.Electronics
    else -> DealsSymbol.Deals
}
