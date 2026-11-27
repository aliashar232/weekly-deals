package ca.weeklydeals.app.ui.cover

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.weeklydeals.app.data.cart.CheckoutSession
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsText

/**
 * Checkout on Amazon.ca in a private, in-app browser (backlog #55, design doc 3.2.2, 3.2.11 and
 * 3.3.1.a as proposed). Never Chrome or Custom Tabs, which share the phone's history and
 * cookies, and never the Amazon app (see [CheckoutNavigation]). The user signs in to their own
 * Amazon account and pays there; the app never sees card details and never claims an order was
 * placed, because it cannot know.
 *
 * Everything the browser stored is wiped on Close, after two minutes in the background, and on
 * the next start if the app was killed (see [CheckoutSession]).
 */
@Composable
fun CheckoutScreen(url: String, session: CheckoutSession?, onClose: () -> Unit) {
    val fallbackTitle = remember(url) {
        if (url.contains("instacart", ignoreCase = true)) "Instacart" else "Amazon.ca"
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var title by remember(fallbackTitle) { mutableStateOf(fallbackTitle) }
    var progress by remember { mutableIntStateOf(0) }
    val close by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    val timeout = remember(scope) { BackgroundTimeout(scope) { close() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> timeout.onBackground()
                Lifecycle.Event.ON_START -> timeout.onForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            timeout.onForeground()
        }
    }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else close()
    }

    Column(Modifier.fillMaxSize().testTag("checkoutScreen")) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { close() }, modifier = Modifier.testTag("checkoutClose")) {
                Text("Close", color = DealsGreen, fontWeight = FontWeight.SemiBold)
            }
            Text(
                title,
                color = DealsText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        }
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = DealsGreen,
                trackColor = Color.Transparent,
            )
        } else {
            HorizontalDivider(color = DealsBorder)
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("checkoutBrowser"),
            factory = { context ->
                session?.markOpened()
                privateBrowser(
                    context = context,
                    onTitle = { title = it.ifBlank { fallbackTitle } },
                    onProgress = { progress = it },
                ).also {
                    webView = it
                    it.loadUrl(url)
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.clearHistory()
                view.clearCache(true)
                view.clearFormData()
                view.destroy()
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webView = null
            // Never let a wipe failure crash the cover; the next start wipes again.
            runCatching { session?.clear() }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled") // Amazon's sign-in and checkout need JavaScript; no bridge is exposed.
private fun privateBrowser(
    context: android.content.Context,
    onTitle: (String) -> Unit,
    onProgress: (Int) -> Unit,
): WebView = WebView(context).apply {
    // No password manager or autofill service may save the Amazon login on the phone.
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        setGeolocationEnabled(false)
    }
    setDownloadListener { _, _, _, _, _ -> /* Downloads would leave files behind; ignore them. */ }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            !CheckoutNavigation.allows(request.url.toString())

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            onProgress(1)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            onProgress(100)
            view.title?.let(onTitle)
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
        override fun onReceivedTitle(view: WebView, title: String?) {
            title?.let(onTitle)
        }
    }
}
