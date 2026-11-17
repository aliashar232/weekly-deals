package ca.weeklydeals.app.data.deals

import java.net.URI

/** Only public Amazon photo hosts; reject local files, embedded credentials and arbitrary hosts. */
fun isAmazonImageUrl(value: String): Boolean = runCatching {
    val uri = URI(value)
    uri.scheme == "https" && uri.host in setOf("m.media-amazon.com", "images-na.ssl-images-amazon.com", "images-eu.ssl-images-amazon.com") &&
        uri.userInfo == null && uri.port in setOf(-1, 443) && uri.rawQuery == null && uri.fragment == null &&
        Regex("^/images/I/[A-Za-z0-9+_.,%~-]+\\.(jpg|jpeg|png|webp)$").matches(uri.rawPath.orEmpty())
}.getOrDefault(false)
