package app.minidj

/* The window: Mini DJ's own player page, the very one of the desktop app, in a WebView, talking to the DjService on this device.
   The music is the service's: leaving the app, or turning the screen off, never stops it. */

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.os.PowerManager
import android.provider.Settings

class MainActivity : Activity() {
    private val BG = 0xFF07080C.toInt()
    private lateinit var web: WebView
    private var loadedPort = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.setBackgroundColor(BG)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            /* the player's own pages stay here; anything else (a link to YouTube) opens outside */
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                if (req.url.host == "127.0.0.1") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, req.url)) } catch (e: Exception) { }
                return true
            }
        }
        /* Android 15 draws every app behind its own bars (the clock, the buttons): this frame keeps the page between them */
        val frame = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(BG); addView(web, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        setContentView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        askBattery()
    }

    /* the service may have been ended while the app was away: started again, and the page reloaded if its server changed */
    override fun onResume() {
        super.onResume()
        startService(Intent(this, DjService::class.java))
        val go = { p: Int -> runOnUiThread { if (p != loadedPort) { loadedPort = p; web.loadUrl("http://127.0.0.1:$p/?desktop&audio") } } }
        synchronized(DjService.ready) { if (DjService.port > 0) go(DjService.port) else DjService.ready.add(go) }
    }

    /* ONCE: some tablets (Samsung, Xiaomi…) kill a music app with the screen off unless battery optimization is off for it */
    @SuppressLint("BatteryLife")
    private fun askBattery() {
        val prefs = getSharedPreferences("minidj", MODE_PRIVATE)
        if (prefs.getBoolean("askedBattery", false)) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        prefs.edit().putBoolean("askedBattery", true).apply()
        try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) } catch (e: Exception) { }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else moveTaskToBack(true) }   // back = to the background, the music goes on

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
