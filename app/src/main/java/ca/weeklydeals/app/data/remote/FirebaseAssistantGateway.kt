package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.ui.help.AssistantGateway
import ca.weeklydeals.app.ui.help.AssistantMode
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** The API key is held by the backend. Only a fixed topic or a shopping question leaves here. */
class FirebaseAssistantGateway(private val functions: FirebaseFunctions) : AssistantGateway {
    override suspend fun answer(mode: AssistantMode, questionOrTopic: String): String = withTimeout(25_000) {
        val payload = if (mode == AssistantMode.Guide) mapOf("mode" to "guide", "topic" to questionOrTopic)
        else mapOf("mode" to "shopping", "question" to questionOrTopic)
        val response = functions.getHttpsCallable("askAssistant").call(payload).await().data as? Map<*, *>
        val text = response?.get("text") as? String
        check(!text.isNullOrBlank())
        text.take(2500)
    }
}
