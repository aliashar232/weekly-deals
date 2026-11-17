package ca.weeklydeals.app.ui.fakecall

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.fakecall.CallPhase
import ca.weeklydeals.app.data.fakecall.IncomingCallModel
import ca.weeklydeals.app.data.fakecall.IncomingCallState

private val CallBackground = Color(0xFF14181D)
private val AnswerGreen = Color(0xFF2E9E5B)
private val DeclineRed = Color(0xFFD64545)

/** A generic phone call. Deliberately plain: no app name, logo or colours from the app. */
@Composable
fun IncomingCallScreen(
    callerName: String,
    state: IncomingCallState,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onEnd: () -> Unit,
) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(Modifier.fillMaxSize().background(CallBackground).safeDrawingPadding().testTag("incomingCallScreen")) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(48.dp))
                Box(Modifier.size(96.dp).background(Color(0xFF3A4350), CircleShape), contentAlignment = Alignment.Center) {
                    Text(callerName.take(1).uppercase(), color = Color.White, fontSize = 40.sp)
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    callerName,
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("callCallerName"),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (state.phase == CallPhase.IN_CALL) {
                        IncomingCallModel.formatDuration(state.elapsedSeconds)
                    } else {
                        stringResource(R.string.call_incoming)
                    },
                    color = Color(0xFFB8C0CC),
                    fontSize = 18.sp,
                    modifier = Modifier.testTag("callStatus"),
                )
                if (state.phase == CallPhase.IN_CALL) {
                    Text(stringResource(R.string.call_in_call), color = Color(0xFFB8C0CC), fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                if (state.phase == CallPhase.IN_CALL) {
                    CallButton(R.string.call_end, DeclineRed, onEnd, "callEnd")
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        CallButton(R.string.call_decline, DeclineRed, onDecline, "callDecline")
                        CallButton(R.string.call_answer, AnswerGreen, onAnswer, "callAnswer")
                    }
                }
            }
        }
    }
}

@Composable
private fun CallButton(label: Int, color: Color, onClick: () -> Unit, tag: String) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = Modifier.size(104.dp).testTag(tag),
    ) {
        Text(stringResource(label), textAlign = TextAlign.Center, fontSize = 15.sp)
    }
}
