package ca.weeklydeals.app.ui.checkin

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R

@Composable
fun CrisisCard(showNeckInjuryAdvice: Boolean = false, offerText: Boolean = false) {
    val context = LocalContext.current
    var dialerUnavailable by remember { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.wwf_crisis_title))
            Text(stringResource(R.string.wwf_crisis_intro))
            if (showNeckInjuryAdvice) Text(stringResource(R.string.wwf_neck_advice))
            for ((number, label) in listOf("911" to R.string.wwf_911, "211" to R.string.wwf_211, "811" to R.string.wwf_811)) {
                Button(onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
                        dialerUnavailable = false
                    } catch (_: ActivityNotFoundException) {
                        dialerUnavailable = true
                    }
                }) { Text(stringResource(label)) }
            }
            if (offerText) Button(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:211")))
                    dialerUnavailable = false
                } catch (_: ActivityNotFoundException) { dialerUnavailable = true }
            }) { Text(stringResource(R.string.wwf_text211)) }
            if (dialerUnavailable) Text(stringResource(R.string.wwf_no_dialer))
        }
    }
}
