package app.padelumpire.pop

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.os.SystemClock
import android.util.Log
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import java.io.IOException

/**
 * PadelPop 4: the PadelPop web app, from the APK's own files, full screen. Everything on screen is the web app;
 * this activity only adds what a web page can't do (see [Bridge]): the clicker's volume and media buttons, the
 * phone's speech recognition and voices, the share sheet, and keeping the screen on.
 */
class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var bridge: Bridge
    private var pendingAsk: ((Map<String, Boolean>) -> Unit)? = null
    private var pageReady = false
    private var pendingSignin: Uri? = null
    private var webGone = false

    private val askPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val f = pendingAsk; pendingAsk = null; f?.invoke(res)
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    /** Runs [then] with true once the app may use all of [perms] (asks for the missing ones). */
    fun withPermissions(perms: List<String>, then: (Boolean) -> Unit) {
        val missing = perms.filterNot(::granted)
        if (missing.isEmpty()) { then(true); return }
        if (pendingAsk != null) { main.postDelayed({ withPermissions(perms, then) }, 300); return }
        pendingAsk = { _ -> then(perms.all(::granted)) }
        askPerms.launch(missing.toTypedArray())
    }

    /** Runs [then] with true once the app may use the microphone. */
    fun withMic(then: (Boolean) -> Unit) = withPermissions(listOf(Manifest.permission.RECORD_AUDIO), then)

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) WebView.setWebContentsDebuggingEnabled(true)

        // The web app is served from the APK at a real https address, so it behaves exactly as on the web.
        val loader = WebViewAssetLoader.Builder().setDomain(HOST).addPathHandler("/", WebFiles()).build()

        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0A16"))
            isFocusable = true
            isFocusableInTouchMode = true
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                setSupportZoom(false)
                builtInZoomControls = false
                textZoom = 100
                userAgentString = "$userAgentString PadelPopApp/4"
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)

                override fun onPageFinished(view: WebView, url: String) {
                    pageReady = true
                    pendingSignin?.let { pendingSignin = null; deliverSignin(it) }
                }

                // If the page's renderer dies (out of memory, or a WebView update), Android closes the whole app with
                // "PadelPop has a bug" unless the app handles it. Start the page again instead; matches are saved per
                // point, so nothing is lost. A second crash right after the first closes quietly instead of looping.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    Log.w("PadelPop", "WebView renderer gone (crash=${detail.didCrash()})")
                    val now = SystemClock.elapsedRealtime()
                    val again = now - lastRendererGone < 15_000
                    lastRendererGone = now
                    (view.parent as? android.view.ViewGroup)?.removeView(view)
                    view.destroy()
                    webGone = true
                    if (again) finish() else recreate()
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.host == HOST) return false
                    // Links to other sites open in the browser.
                    try { startActivity(Intent(Intent.ACTION_VIEW, request.url)) } catch (_: ActivityNotFoundException) {}
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                // "My voice" records with the microphone, Court cam with the camera (and the microphone for sound).
                override fun onPermissionRequest(request: PermissionRequest) {
                    val wants = request.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
                    if (wants.isEmpty()) { request.deny(); return }
                    val perms = wants.map { if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) Manifest.permission.CAMERA else Manifest.permission.RECORD_AUDIO }
                    runOnUiThread { withPermissions(perms) { ok -> if (ok) request.grant(wants.toTypedArray()) else request.deny() } }
                }
            }
        }
        bridge = Bridge(this, web)
        web.addJavascriptInterface(bridge, "PadelNative")
        WatchLink.attach(web)
        setContentView(web)
        web.requestFocus()
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        if (web.url == null) web.loadUrl("https://$HOST/")
        handleIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** padelpop://signin?s=STATE&t=TOKEN: the browser signed in and sends the session back; the web app checks it. */
    private fun handleIntent(intent: Intent?) {
        val u = intent?.data ?: return
        if (u.scheme != "padelpop" || u.host != "signin") return
        setIntent(Intent(intent).setData(null))
        if (pageReady) deliverSignin(u) else pendingSignin = u
    }

    private fun deliverSignin(u: Uri) {
        val s = u.getQueryParameter("s").orEmpty()
        val t = u.getQueryParameter("t").orEmpty()
        if (!SAFE.matches(s) || !SAFE.matches(t)) return
        web.evaluateJavascript("window.__pp&&__pp.signin&&__pp.signin('$s','$t')", null)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
    }

    /**
     * The clicker. While the scoreboard (or the clicker test) is open, the volume and media buttons are sent to the
     * web app as the same key presses a keyboard-mode clicker makes, so 1 press = Blue, 2 = Red, 3 = undo and a hold
     * reads the score. Elsewhere the volume buttons change the volume as usual. Keyboard keys (Enter, Page Down,
     * arrows, space) reach the web app directly.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = CLICKER_KEYS[event.keyCode]
        if (key != null && bridge.clickerOn && !webGone) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> sendKey("keydown", key, event.repeatCount > 0)
                KeyEvent.ACTION_UP -> sendKey("keyup", key, false)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun sendKey(type: String, key: String, repeat: Boolean) {
        web.evaluateJavascript(
            "document.body&&document.body.dispatchEvent(new KeyboardEvent('$type',{key:'$key',code:'$key',repeat:$repeat,bubbles:true,cancelable:true}))",
            null,
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!webGone) web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        if (!webGone) web.onPause()
        bridge.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (!webGone) web.onResume()
    }

    override fun onDestroy() {
        WatchLink.attach(null)
        bridge.destroy()
        if (!webGone) web.destroy()
        super.onDestroy()
    }

    /** The web app's files, packed in the APK under assets/web. Any page address falls back to index.html. */
    private inner class WebFiles : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            val p = path.trimStart('/').ifEmpty { "index.html" }
            return open(p) ?: if ('.' !in p.substringAfterLast('/')) open("index.html") else null
        }

        private fun open(p: String): WebResourceResponse? = try {
            val stream = assets.open("web/$p")
            WebResourceResponse(mime(p), if (mime(p).startsWith("text/") || p.endsWith(".js")) "utf-8" else null, stream)
        } catch (_: IOException) { null }

        private fun mime(p: String) = when (p.substringAfterLast('.').lowercase()) {
            "html" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "json", "webmanifest" -> "application/json"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "svg" -> "image/svg+xml"
            "webp" -> "image/webp"
            "ttf" -> "font/ttf"
            "woff2" -> "font/woff2"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "wasm" -> "application/wasm"
            else -> "application/octet-stream"
        }
    }

    companion object {
        const val HOST = "appassets.androidplatform.net"
        /** When the page's renderer last died (survives recreate, not a restart of the app). */
        private var lastRendererGone = 0L
        private val SAFE = Regex("^[A-Za-z0-9]{16,64}$")
        private val CLICKER_KEYS = mapOf(
            KeyEvent.KEYCODE_VOLUME_UP to "AudioVolumeUp",
            KeyEvent.KEYCODE_VOLUME_DOWN to "AudioVolumeDown",
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "MediaPlayPause",
            KeyEvent.KEYCODE_MEDIA_PLAY to "MediaPlayPause",
            KeyEvent.KEYCODE_MEDIA_PAUSE to "MediaPlayPause",
            KeyEvent.KEYCODE_HEADSETHOOK to "MediaPlayPause",
            KeyEvent.KEYCODE_MEDIA_NEXT to "MediaTrackNext",
            KeyEvent.KEYCODE_MEDIA_PREVIOUS to "MediaTrackPrevious",
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to "MediaTrackNext",
            KeyEvent.KEYCODE_MEDIA_REWIND to "MediaTrackPrevious",
        )
    }
}

/** The Android share sheet, for navigator.share. */
internal fun ComponentActivity.share(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try { startActivity(Intent.createChooser(send, null)) } catch (_: ActivityNotFoundException) {}
}
