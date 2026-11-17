package ca.weeklydeals.app.ui.cover

/**
 * Which pages the private checkout browser may open (backlog #55, design doc 3.2.11 as
 * proposed). Only `https` pages load, inside the app. Every other scheme is refused, so an
 * `intent:` link or the Amazon app's own links can never hand the user to the Amazon app, which
 * would open signed in to the phone's main account, and nothing opens outside the app.
 *
 * Other `https` sites are allowed on purpose: a card payment can redirect to the bank's own
 * verification page.
 */
internal object CheckoutNavigation {
    fun allows(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val host = url.substring("https://".length).takeWhile { it != '/' && it != '?' && it != '#' }
        return host.isNotBlank() && '@' !in host
    }
}
