package ca.weeklydeals.app.data.supportchat

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Sends the bounded chat history to the chat service. Nothing is stored; failures throw so the screen can fall back offline. */
fun interface SupportChatClient {
    suspend fun reply(history: List<ChatTurn>): String
}

class GroqChatClient(private val apiKey: String, private val endpoint: String, private val model: String) : SupportChatClient {
    override suspend fun reply(history: List<ChatTurn>): String = withContext(Dispatchers.IO) {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = SupportChat.TIMEOUT_MS
            connection.readTimeout = SupportChat.TIMEOUT_MS
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(SupportChat.buildRequest(history, model).toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Chat service returned ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            SupportChat.parseResponse(body) ?: throw IOException("Empty reply")
        } finally {
            connection.disconnect()
        }
    }
}
