package com.kosh.budget

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.kosh.budget.ui.KoshAppNav
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.PickedFile
import com.kosh.budget.ui.lock.AppLock
import com.kosh.budget.ui.lock.LockScreen
import com.kosh.budget.ui.theme.KoshTheme
import com.kosh.budget.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {
    private lateinit var app: KoshApp
    private val vm: MainViewModel by viewModels { MainViewModel.factory(application as KoshApp) }
    private var locked by mutableStateOf(false)
    private var lastStopAt = 0L
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = application as KoshApp
        locked = AppLock.isActive(app, this)

        lifecycleScope.launch {
            app.settings.state.collect { s ->
                if (s.blockScreenshots) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        setContent {
            val settings by app.settings.state.collectAsState()
            KoshTheme(settings) {
                val dark = LocalPalette.current.isDark
                LaunchedEffect(dark) {
                    val style = if (dark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                Box(Modifier.fillMaxSize()) {
                    KoshAppNav(app, vm)
                    if (locked) {
                        BackHandler { moveTaskToBack(true) }
                        LockScreen(
                            pinEnabled = AppLock.pinActive(app),
                            pinLength = app.secrets.pinLength(),
                            fingerprintAvailable = settings.fingerprintLock && if (AppLock.pinActive(app)) {
                                AppLock.biometricAvailable(this@MainActivity)
                            } else {
                                AppLock.phoneLockAvailable(this@MainActivity)
                            },
                            verifyPin = { app.secrets.verifyPin(it) },
                            onFingerprint = {
                                AppLock.prompt(this@MainActivity, app) { ok -> if (ok) unlock() }
                            },
                            onUnlocked = { unlock() }
                        )
                    }
                }
            }
        }
        handleIncoming(intent)
    }

    private fun unlock() {
        locked = false
        lastStopAt = 0L
    }

    override fun onStart() {
        super.onStart()
        if (started && !locked && lastStopAt != 0L && AppLock.isActive(app, this)) {
            val away = SystemClock.elapsedRealtime() - lastStopAt
            if (away >= app.settings.state.value.lockTimeoutSec * 1000L) locked = true
        }
        started = true
    }

    override fun onStop() {
        lastStopAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    /** A statement shared or opened from Gmail, Files, Chrome, or SMS text shared from Messages. */
    private fun handleIncoming(i: Intent?) {
        if (i == null) return
        val action = i.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_VIEW) return
        val uri: Uri? = if (action == Intent.ACTION_VIEW) {
            i.data
        } else {
            IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
        }
        if (uri != null) {
            lifecycleScope.launch {
                val picked = withContext(Dispatchers.IO) { readPicked(uri) }
                if (picked != null) {
                    vm.offerFile(picked)
                } else {
                    Toast.makeText(this@MainActivity, "Could not open that file.", Toast.LENGTH_LONG).show()
                }
            }
        } else if (action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) vm.offerFile(PickedFile("Shared messages", ByteArray(0), text))
        }
        // Handled once: a later recreation must not import it again.
        i.action = null
    }

    private fun readPicked(uri: Uri): PickedFile? = try {
        var name = uri.lastPathSegment ?: "statement"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { name = it }
        }
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes == null || bytes.isEmpty() || bytes.size > 30_000_000) null else PickedFile(name, bytes, null)
    } catch (e: Exception) {
        null
    }
}
