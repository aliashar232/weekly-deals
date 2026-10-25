package ca.weeklydeals.app.ui.components

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.theme.DealsGreen

@Composable
fun QuickExitButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).testTag("quickExitButton"),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, DealsGreen),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DealsGreen),
    ) {
        DealsIcon(DealsSymbol.Exit, DealsGreen, Modifier.size(20.dp))
        Spacer(Modifier.width(5.dp))
        Text(stringResource(R.string.hidden_quick_exit_70f0), fontSize = 12.sp, color = DealsGreen)
    }
}
