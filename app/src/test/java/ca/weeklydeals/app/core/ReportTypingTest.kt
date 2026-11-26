package ca.weeklydeals.app.core

import android.view.inputmethod.InputConnection
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.jvm.functions.Function0
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportTypingTest {
    @Test
    fun `text edits report empty null unicode and very long values before forwarding them`() {
        val target = RecordingConnection()
        var reports = 0
        val connection = typingConnection(target) { reports++ }
        val longText = "Café 🍁 ".repeat(1_500)

        assertTrue(connection.commitText("", 0))
        assertTrue(connection.setComposingText(null, -1))
        assertTrue(connection.commitText(longText, Int.MAX_VALUE))

        assertEquals(3, reports)
        assertEquals(
            listOf(
                Call("commitText", listOf("", 0), 1),
                Call("setComposingText", listOf(null, -1), 2),
                Call("commitText", listOf(longText, Int.MAX_VALUE), 3),
            ),
            target.calls,
        )
    }

    @Test
    fun `all other editing operations report even when the target rejects them`() {
        val target = RecordingConnection(result = false)
        var reports = 0
        val connection = typingConnection(target) { reports++ }

        assertFalse(connection.commitCompletion(null))
        assertFalse(connection.deleteSurroundingText(0, Int.MAX_VALUE))
        assertFalse(connection.deleteSurroundingTextInCodePoints(Int.MAX_VALUE, 0))
        assertFalse(connection.sendKeyEvent(null))
        assertFalse(connection.performEditorAction(Int.MIN_VALUE))

        assertEquals(5, reports)
        assertEquals(
            listOf("commitCompletion", "deleteSurroundingText", "deleteSurroundingTextInCodePoints", "sendKeyEvent", "performEditorAction"),
            target.calls.map { it.name },
        )
        assertTrue(target.calls.map { it.reportsWhenForwarded } == (1..5).toList())
    }

    @Test
    fun `reading text and closing the connection do not count as typing`() {
        val target = RecordingConnection()
        var reports = 0
        val connection = typingConnection(target) { reports++ }

        connection.getTextBeforeCursor(Int.MAX_VALUE, 0)
        connection.closeConnection()

        assertEquals(0, reports)
        assertEquals(listOf("getTextBeforeCursor", "closeConnection"), target.calls.map { it.name })
    }

    private fun typingConnection(target: InputConnection, onTyping: () -> Unit): InputConnection {
        val type = Class.forName("ca.weeklydeals.app.core.TypingConnection")
        val constructor = type.getDeclaredConstructor(InputConnection::class.java, Function0::class.java)
        constructor.isAccessible = true
        return constructor.newInstance(target, onTyping) as InputConnection
    }

    private data class Call(val name: String, val arguments: List<Any?>, val reportsWhenForwarded: Int)

    private class RecordingConnection(private val result: Boolean = true) : InvocationHandler {
        val calls = mutableListOf<Call>()
        var reports = 0

        val proxy: InputConnection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
            this,
        ) as InputConnection

        override fun invoke(proxy: Any, method: Method, arguments: Array<Any?>?): Any? {
            calls += Call(method.name, arguments?.toList().orEmpty(), reports)
            return when (method.returnType) {
                java.lang.Boolean.TYPE -> result
                java.lang.Integer.TYPE -> 0
                else -> null
            }
        }
    }

    private fun typingConnection(target: RecordingConnection, onTyping: () -> Unit): InputConnection {
        val original = target.reports
        return typingConnection(target.proxy) {
            onTyping()
            target.reports++
            check(target.reports > original)
        }
    }
}
