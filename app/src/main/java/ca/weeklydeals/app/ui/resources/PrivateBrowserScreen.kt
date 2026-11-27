package ca.weeklydeals.app.ui.resources

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.components.QuickExitButton
import ca.weeklydeals.app.ui.cover.BackgroundTimeout
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText

/**
 * Private in-app browser for hidden-app resource websites (#113).
 *
 * Keeps a generic title (never displays sensitive page titles or external branding), allows only
 * `https://` URLs inside the WebView, disables autofill/downloads/geolocation/file access, and
 * wipes cookies, cache, history, form data, and WebStorage on close, after 2 minutes in the
 * background, and on next app start if the process was killed while open.
 */
@Composable
fun PrivateBrowserScreen(
    url: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    session: PrivateBrowserSession? = null,
    onQuickExit: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activeSession = session ?: remember(context) { PrivateBrowserSession.forContext(context) }
    val safeUrl = remember(url) { PrivateBrowserPolicy.normalizeUrl(url) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var closed by remember { mutableStateOf(false) }
    val latestOnClose by rememberUpdatedState(onClose)

    fun closeAndWipe() {
        if (closed) return
        closed = true
        runCatching { activeSession.clear() }
        latestOnClose()
    }

    val scope = rememberCoroutineScope()
    val timeout = remember(scope) { BackgroundTimeout(scope) { closeAndWipe() } }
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
        if (view != null && view.canGoBack()) view.goBack() else closeAndWipe()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("privateBrowserScreen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(
                onClick = ::closeAndWipe,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("privateBrowserClose"),
            ) {
                Text(
                    text = stringResource(R.string.private_browser_close),
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.private_browser_title),
                color = DealsText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .testTag("privateBrowserTitle"),
            )
            if (onQuickExit != null) {
                QuickExitButton(onClick = {
                    runCatching { activeSession.clear() }
                    onQuickExit()
                })
            }
        }
        Text(
            text = stringResource(R.string.private_browser_notice),
            color = DealsMuted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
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

        if (safeUrl == null) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.private_browser_https_only),
                    color = DealsText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("privateBrowserBlocked"),
                )
            }
        } else {
            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("privateBrowserWebView"),
                factory = { viewContext ->
                    activeSession.markOpened()
                    buildPrivateWebView(
                        context = viewContext,
                        onProgress = { progress = it },
                    ).also { view ->
                        webView = view
                        view.loadUrl(safeUrl)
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
    }

    DisposableEffect(Unit) {
        onDispose {
            webView = null
            // Always wipe on dispose (close, quick exit, or auto-lock); never crash on wipe error.
            runCatching { activeSession.clear() }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled") // Resource websites need JS to render; no JS bridge is exposed.
private fun buildPrivateWebView(
    context: Context,
    onProgress: (Int) -> Unit,
): WebView = WebView(context).apply {
    // Prevent password managers or autofill services from storing data from private browsing.
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        cacheMode = WebSettings.LOAD_NO_CACHE
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        setGeolocationEnabled(false)
    }
    setDownloadListener { _, _, _, _, _ -> /* Downloads leave files on the phone; ignore them. */ }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            !PrivateBrowserPolicy.allows(request.url.toString())

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            onProgress(1)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            onProgress(100)
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
    }
}
