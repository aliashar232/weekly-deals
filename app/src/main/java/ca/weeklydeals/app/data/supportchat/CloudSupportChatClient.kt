package ca.weeklydeals.app.data.supportchat

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Sends the bounded chat history to the chat service. Nothing is stored; failures throw so the screen can fall back offline. */
fun interface SupportChatClient {
    suspend fun reply(history: List<ChatTurn>): String
}

/**
 * "Talk it through" through the `talkItThrough` Cloud Function (#135). The Groq key, system prompt and
 * daily limits are held by the backend, so no AI key ships in the APK.
 */
class CloudSupportChatClient(private val functions: FirebaseFunctions) : SupportChatClient {
    override suspend fun reply(history: List<ChatTurn>): String = withTimeout(SupportChat.TIMEOUT_MS + 5_000L) {
        val response = functions.getHttpsCallable("talkItThrough").call(SupportChat.callablePayload(history)).await().data as? Map<*, *>
        val text = (response?.get("text") as? String)?.let(SupportChat::plainText)
        check(!text.isNullOrBlank())
        text.take(2500)
    }
}
