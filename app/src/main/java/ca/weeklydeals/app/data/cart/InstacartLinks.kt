package ca.weeklydeals.app.data.cart

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One basket line sent to Instacart: only a product name and a quantity, never anything personal. */
data class InstacartItem(val name: String, val quantity: Int)

/**
 * Hands the cover basket to Instacart (backlog #108), where the shopper picks a real store and
 * pays. Uses Instacart's "Create shopping list page" API. Only product names and quantities
 * are sent, under the neutral title "Weekly basket". Works only when an API key is set;
 * otherwise (or on any failure) it returns null and Amazon stays the checkout.
 */
class InstacartLinks(
    private val apiKey: String,
    private val baseUrl: String = PRODUCTION_HOST,
    private val post: (url: String, key: String, body: String) -> String? = ::httpPost,
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    /** The Instacart page for this basket, or null (no key, nothing to send, or the call failed). */
    suspend fun shoppingListUrl(items: List<InstacartItem>): String? {
        if (!isConfigured) return null
        val body = requestBody(items) ?: return null
        return try {
            val response = withContext(Dispatchers.IO) { post("$baseUrl$PATH", apiKey, body) }
            response?.let(::parseUrl)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val PRODUCTION_HOST = "https://connect.instacart.com"
        const val DEVELOPMENT_HOST = "https://connect.dev.instacart.tools"
        const val PATH = "/idp/v1/products/products_link"
        const val TITLE = "Weekly basket"
        const val TIMEOUT_MS = 10_000
        const val MAX_NAME_LENGTH = 120

        /** The JSON request body; null when no usable line is left. */
        fun requestBody(items: List<InstacartItem>): String? {
            val lines = items
                .map { it.name.trim().take(MAX_NAME_LENGTH) to it.quantity }
                .filter { (name, quantity) -> name.isNotEmpty() && quantity > 0 }
                .distinctBy { (name, _) -> name.lowercase() }
                .take(CartRepository.MAX_LINES)
            if (lines.isEmpty()) return null
            val array = JSONArray()
            for ((name, quantity) in lines) {
                val measurements = JSONArray().put(
                    JSONObject()
                        .put("quantity", quantity.coerceIn(1, CartRepository.MAX_QUANTITY))
                        .put("unit", "each"),
                )
                array.put(
                    JSONObject()
                        .put("name", name)
                        .put("line_item_measurements", measurements),
                )
            }
            return JSONObject()
                .put("title", TITLE)
                .put("link_type", "shopping_list")
                .put("line_items", array)
                .toString()
        }

        /** The `products_link_url` of a response, only if it is an https link. */
        fun parseUrl(response: String): String? = try {
            JSONObject(response).optString("products_link_url").takeIf {
                it.startsWith("https://", ignoreCase = true)
            }
        } catch (_: Exception) {
            null
        }

        private fun httpPost(url: String, key: String, body: String): String? {
            val connection = URL(url).openConnection() as HttpURLConnection
            return try {
                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $key")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode !in 200..299) null
                else connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
    }
}
