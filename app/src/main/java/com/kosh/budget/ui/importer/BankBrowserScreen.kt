package com.kosh.budget.ui.importer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kosh.budget.ui.PickedFile
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.theme.LocalPalette
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private class Site(val name: String, val url: String)

/** Receives a downloaded blob from the page's JavaScript. Only hands the bytes to the review screen. */
private class DownloadBridge(private val onData: (String, ByteArray?) -> Unit) {
    @JavascriptInterface
    fun onBlob(dataUrl: String, name: String) {
        val b64 = dataUrl.substringAfter("base64,", "")
        val bytes = try {
            if (b64.isEmpty()) null else Base64.decode(b64, Base64.DEFAULT)
        } catch (e: Exception) {
            null
        }
        onData(name, bytes)
    }
}

private val sites = listOf(
    Site("State Bank of India (OnlineSBI)", "https://retail.onlinesbi.sbi/retail/login.htm"),
    Site("Canara Bank", "https://online.canarabank.in/"),
    Site("SBI Card", "https://www.sbicard.com/"),
    Site("HDFC Bank", "https://netbanking.hdfcbank.com/netbanking/"),
    Site("ICICI Bank", "https://www.icicibank.com/"),
    Site("Axis Bank", "https://www.axisbank.com/"),
    Site("Yes Bank", "https://www.yesbank.in/"),
    Site("RBL Bank", "https://www.rblbank.com/")
)

/**
 * Opens a bank's own website inside Kosh. The person logs in themselves; when they download a statement,
 * Kosh receives that file. Kosh never reads or stores the login, and cookies are wiped on exit.
 */
@Composable
fun BankBrowserScreen(onBack: () -> Unit, onFile: (PickedFile) -> Unit) {
    var url by remember { mutableStateOf<String?>(null) }
    val current = url
    if (current == null) {
        BankChooser(onBack = onBack, onPick = { url = it })
    } else {
        BankWebView(current, onClose = { url = null }, onFile = onFile)
    }
}

@Composable
private fun BankChooser(onBack: () -> Unit, onPick: (String) -> Unit) {
    val p = LocalPalette.current
    var custom by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(navigation = { TopBarBack(onBack) }, title = { TopBarTitle("Bank website") })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Log in to your bank here, open Account Statement, choose the dates and download PDF, Excel or CSV. " +
                    "Kosh catches the file and shows it for review. You type your own login on the bank's page; Kosh cannot see it.",
                fontSize = 13.sp, color = p.muted
            )
            for (s in sites) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface)
                        .clickable { onPick(s.url) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.text, modifier = Modifier.weight(1f))
                    Text("Open", fontSize = 13.sp, color = p.accent)
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = custom, onValueChange = { custom = it },
                label = { Text("Another website address") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val u = custom.trim()
                    onPick(if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u")
                },
                enabled = custom.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
            ) { Text("Open") }
            Text(
                "If a download does not arrive in Kosh, save it with Chrome instead and use Share → Kosh.",
                fontSize = 12.sp, color = p.faint
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BankWebView(startUrl: String, onClose: () -> Unit, onFile: (PickedFile) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    var progress by remember { mutableIntStateOf(0) }
    val webRef = remember { mutableListOf<WebView>() }
    val latestOnFile by rememberUpdatedState(onFile)

    fun deliver(name: String, bytes: ByteArray) {
        main.post {
            if (bytes.isEmpty()) {
                Toast.makeText(context, "The download was empty.", Toast.LENGTH_LONG).show()
            } else {
                latestOnFile(PickedFile(name, bytes, null))
            }
        }
    }

    fun fail(msg: String) {
        main.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
    }

    val bridge = remember {
        DownloadBridge { name, bytes ->
            if (bytes == null) fail("Could not read the download.") else deliver(name, bytes)
        }
    }

    BackHandler {
        val w = webRef.firstOrNull()
        if (w != null && w.canGoBack()) w.goBack() else onClose()
    }

    DisposableEffect(Unit) {
        onDispose {
            // Leave nothing behind: logins, cookies and cached pages are wiped when the browser closes.
            try {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                webRef.firstOrNull()?.let { w ->
                    w.clearCache(true)
                    w.clearHistory()
                    w.destroy()
                }
                webRef.clear()
            } catch (e: Exception) {
            }
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(navigation = { TopBarBack(onClose) }, title = { TopBarTitle("Bank website") })
        if (progress in 1..99) {
            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth(), color = p.accent, trackColor = p.surface)
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.setSupportMultipleWindows(false)
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    // Some banks refuse embedded browsers, so identify as a normal mobile browser.
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    addJavascriptInterface(bridge, "KoshBridge")
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val scheme = request.url.scheme ?: return true
                            return scheme != "http" && scheme != "https"
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            progress = 5
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            progress = 100
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    setDownloadListener { dlUrl, userAgent, contentDisposition, mimeType, _ ->
                        val name = URLUtil.guessFileName(dlUrl, contentDisposition, mimeType)
                        when {
                            dlUrl.startsWith("blob:") -> {
                                val safeName = name.replace("'", "")
                                val js = "(function(){var x=new XMLHttpRequest();x.open('GET','$dlUrl',true);x.responseType='blob';" +
                                    "x.onload=function(){var r=new FileReader();r.onloadend=function(){KoshBridge.onBlob(r.result,'$safeName');};" +
                                    "r.readAsDataURL(x.response);};x.send();})();"
                                post { evaluateJavascript(js, null) }
                                Toast.makeText(context, "Reading download…", Toast.LENGTH_SHORT).show()
                            }
                            dlUrl.startsWith("data:") -> {
                                val b64 = dlUrl.substringAfter("base64,", "")
                                if (b64.isEmpty()) fail("Could not read the download.") else deliver(name, Base64.decode(b64, Base64.DEFAULT))
                            }
                            else -> {
                                Toast.makeText(context, "Downloading…", Toast.LENGTH_SHORT).show()
                                val cookie = CookieManager.getInstance().getCookie(dlUrl)
                                thread {
                                    try {
                                        val c = URL(dlUrl).openConnection() as HttpURLConnection
                                        c.instanceFollowRedirects = true
                                        c.connectTimeout = 20000
                                        c.readTimeout = 60000
                                        if (cookie != null) c.setRequestProperty("Cookie", cookie)
                                        c.setRequestProperty("User-Agent", userAgent)
                                        c.setRequestProperty("Referer", this@apply.url ?: dlUrl)
                                        val code = c.responseCode
                                        if (code !in 200..299) {
                                            fail("The bank did not allow the download here (code $code). Save it with Chrome and share it to Kosh.")
                                        } else {
                                            val bytes = c.inputStream.use { it.readBytes() }
                                            if (bytes.size > 30_000_000) fail("That file is too large.") else deliver(name, bytes)
                                        }
                                    } catch (e: Exception) {
                                        fail("Download failed. Save it with Chrome and share it to Kosh.")
                                    }
                                }
                            }
                        }
                    }
                    loadUrl(startUrl)
                    webRef.add(this)
                }
            }
        )
        Text(
            "Download the statement as PDF, Excel or CSV. Kosh picks it up automatically.",
            fontSize = 12.sp, color = p.muted,
            modifier = Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().padding(10.dp)
        )
    }
}
