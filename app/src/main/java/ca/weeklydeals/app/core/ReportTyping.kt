package ca.weeklydeals.app.core

import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Calls [onTyping] for every edit the on-screen keyboard makes in a text field inside [content].
 * Keyboard taps land on the keyboard's own window, so `Activity.onUserInteraction` never sees
 * them; without this, a survivor writing a long note would be sent to the cover by [AutoLock].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReportTyping(onTyping: () -> Unit, content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                PlatformTextInputMethodRequest { outAttributes ->
                    TypingConnection(request.createInputConnection(outAttributes), onTyping)
                },
            )
        },
        content = content,
    )
}

private class TypingConnection(
    target: InputConnection,
    private val onTyping: () -> Unit,
) : InputConnectionWrapper(target, false) {
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onTyping()
        return super.commitText(text, newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onTyping()
        return super.setComposingText(text, newCursorPosition)
    }

    override fun commitCompletion(text: CompletionInfo?): Boolean {
        onTyping()
        return super.commitCompletion(text)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        onTyping()
        return super.deleteSurroundingText(beforeLength, afterLength)
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
        onTyping()
        return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        onTyping()
        return super.sendKeyEvent(event)
    }

    override fun performEditorAction(editorAction: Int): Boolean {
        onTyping()
        return super.performEditorAction(editorAction)
    }
}
