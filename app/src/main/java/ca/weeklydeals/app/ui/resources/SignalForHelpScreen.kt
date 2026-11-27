package ca.weeklydeals.app.ui.resources

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

/** The three steps of the Canadian Women's Foundation "Signal for Help" hand signal (story 115). */
object SignalForHelp {
    @StringRes
    val stepCaptions: List<Int> = listOf(
        R.string.signal_step_1,
        R.string.signal_step_2,
        R.string.signal_step_3,
    )
}

@Composable
fun SignalForHelpScreen(onClose: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("signalForHelp"),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("signalBack")) {
                Text(stringResource(R.string.signal_back))
            }
        }
        item { Text(stringResource(R.string.signal_title), style = MaterialTheme.typography.titleLarge, color = DealsGreen) }
        item { Text(stringResource(R.string.signal_intro), color = DealsText, style = MaterialTheme.typography.bodyMedium) }
        item { SignalForHelpSteps() }
        item {
            Surface(color = DealsSoftGreen, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.signal_if_title), color = DealsGreen, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.signal_if_calm), color = DealsText)
                    Text(stringResource(R.string.signal_if_yesno), color = DealsText)
                    Text(stringResource(R.string.signal_if_911), color = DealsText)
                }
            }
        }
    }
}

@Composable
fun SignalForHelpSteps(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SignalForHelp.stepCaptions.forEachIndexed { index, caption ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HandDrawing(step = index + 1, modifier = Modifier.size(width = 96.dp, height = 120.dp))
                Text(
                    stringResource(R.string.signal_step_number, index + 1),
                    color = DealsGreen,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(stringResource(caption), color = DealsText, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private val skin = Color(0xFFE8C4A0)
private val outline = Color(0xFF8A6A4A)

@Composable
private fun HandDrawing(step: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val fingerW = w * 0.15f
        val gap = w * 0.03f
        val palmLeft = w * 0.12f
        val palmTop = h * 0.5f
        val palmSize = Size(w * 0.76f, h * 0.42f)
        shape(Offset(palmLeft, palmTop), palmSize, 18f)
        for (i in 0 until 4) {
            val x = palmLeft + i * (fingerW + gap) + 2f
            if (step < 3) {
                val top = h * (0.1f + if (i == 1 || i == 2) 0f else 0.06f)
                shape(Offset(x, top), Size(fingerW, palmTop - top + 10f), 12f)
            } else {
                shape(Offset(x, palmTop + palmSize.height * 0.25f), Size(fingerW, palmSize.height * 0.7f), 12f)
            }
        }
        when (step) {
            1 -> shape(Offset(0f, h * 0.48f), Size(fingerW, h * 0.28f), 12f)
            2 -> shape(Offset(palmLeft + w * 0.1f, palmTop + palmSize.height * 0.3f), Size(w * 0.5f, fingerW), 12f)
            else -> shape(Offset(palmLeft + w * 0.1f, palmTop + palmSize.height * 0.3f), Size(w * 0.5f, fingerW), 12f, alpha = 0.35f)
        }
    }
}

private fun DrawScope.shape(topLeft: Offset, size: Size, radius: Float, alpha: Float = 1f) {
    drawRoundRect(skin.copy(alpha = alpha), topLeft, size, CornerRadius(radius))
    drawRoundRect(outline.copy(alpha = alpha), topLeft, size, CornerRadius(radius), style = Stroke(width = 3f))
}
