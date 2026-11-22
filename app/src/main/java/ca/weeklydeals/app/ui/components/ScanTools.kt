package ca.weeklydeals.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.*

class PrivateScanActivity : CaptureActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
    }
}

@Composable
internal fun ScanButton(label: String, onRead: (String) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(onRead)
    }
    OutlinedButton(onClick = { launcher.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        .setCaptureActivity(PrivateScanActivity::class.java).setBeepEnabled(false).setBarcodeImageEnabled(false)
        .setPrompt(label).setOrientationLocked(false)) }) { Text(label) }
}

@Composable
internal fun CodeImage(code: String, description: String) {
    val bitmap = remember(code) { BarcodeEncoder().encodeBitmap(code, BarcodeFormat.QR_CODE, 800, 800).asImageBitmap() }
    Image(bitmap, description, Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(1f))
}
