package app.alcove

import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.abs

class MainActivity : Activity() {

    companion object {
        private const val TAG = "Alcove"
        const val HOST = "odin.local"
        const val BASE_URL = "https://$HOST/"
        private const val REQ_PICK_ART = 4242
        private const val REQ_ALL_FILES = 4243
        private const val PREFS = "odin"
        private const val PREF_ASKED_STORAGE = "askedStorage"

        // Analog stick → discrete navigation
        private const val STICK_DEADZONE = 0.55f
        private const val REPEAT_FIRST_MS = 300L
        private const val REPEAT_NEXT_MS = 85L
        private const val HOLD_EDIT_MS = 650L       // hold START  → "starthold" to the UI (customize mode)
        private const val HOLD_RELOAD_MS = 1500L    // hold SELECT → reload UI (works even if your JS is broken)
        private const val HOLD_RESET_MS = 5000L     // keep holding SELECT → restore stock UI files
    }

    lateinit var storage: UiStorage
        private set
    lateinit var recompa: RecompaCatalog
    val images by lazy { ImageResizer(cacheDir) }
    lateinit var apps: AppRepository
        private set
    lateinit var library: Library
        private set
    lateinit var scraper: Scraper
        private set
    lateinit var launcher: GameLauncher
        private set
    lateinit var db: GameDb
        private set
    lateinit var backup: Backup
        private set
    lateinit var saves: SaveBackup
        private set
    lateinit var sessions: Sessions
        private set
    lateinit var secrets: Secrets
        private set
    lateinit var device: DeviceInfo
        private set
    lateinit var ra: RetroAchievements
        private set
    val updater by lazy { Updater(this) }

    private lateinit var container: FrameLayout
    private var webView: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private var loadedRoot: File? = null
    private var pendingArtId: String? = null
    private var pendingArtKind = "boxart"

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storage = UiStorage(this)
        db = GameDb(this)
        backup = Backup(db, storage)
        apps = AppRepository(this, storage, db)
        library = Library(this, storage, db)
        apps.library = library
        saves = SaveBackup(storage, library)
        launcher = GameLauncher(this, storage, apps, library, db)
        sessions = Sessions(db, getSharedPreferences(PREFS, MODE_PRIVATE))
        secrets = Secrets(this)
        device = DeviceInfo(this, library)
        ra = RetroAchievements(secrets, cacheDir, library)
        var lastProgress = 0L
        recompa = RecompaCatalog(cacheDir)
        library.recompa = recompa
        Thread { recompa.loadCache(); if (recompa.refresh()) js("window.odinOnAppsChanged && window.odinOnAppsChanged()"); images.trim() }.start()
        scraper = Scraper(storage, library, apps, db, secrets, cacheDir, ArtIndex { assets.open("artindex.bin") }, recompa,
            onProgress = { d, t, f, title ->
                val now = SystemClock.uptimeMillis()
                if (now - lastProgress > 120 || d == t) {
                    lastProgress = now
                    js("window.odinOnScrapeProgress && window.odinOnScrapeProgress($d,$t,$f,${JSONObject.quote(title)})")
                }
            },
            onFinished = { f -> js("window.odinOnScrapeDone && window.odinOnScrapeDone($f)") })
        RomProvider.allowed = { library.allowedRoots.ifEmpty { library.romFolders() } }
        requestHighRefreshRate()

        container = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(container)
        goImmersive()

        // chrome://inspect on your PC: debug builds, or any build with an empty Alcove/.devtools file (for measuring
        // performance on a real install; the inspector is only reachable over USB debugging)
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 || runCatching { File(storage.root, ".devtools").exists() }.getOrDefault(false)) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        storage.ensureFiles()
        backup.restoreIfFresh()   // reinstalled or data cleared: favourites, play time and choices come back
        createWebView()
        reloadUi(showToast = false)
        registerPackageReceiver()
        // Warm caches off the main thread so the first JS calls are instant, then rescan ROMs.
        Thread {
            runCatching { library.loadPlatforms(); library.loadFromDb(); migrateV1(); relinkArt() }
            runCatching { apps.entries() }
            // After setup, every start also looks for new game folders (a new SD card, a "Dreamcast" folder you just copied)
            val st = storage.readJson(UiStorage.SETTINGS)
            val auto = st?.optBoolean("autoScan", true) ?: true
            if (auto && (st?.optBoolean("onboarded") == true || library.romFolders().isNotEmpty())) startScan(discover = true)
        }.start()

        // a first start leaves this to setup, which explains it first; only someone who finished setup and has since
        // lost access is sent to Android's page straight away
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val onboarded = storage.readJson(UiStorage.SETTINGS)?.optBoolean("onboarded") == true
        if (onboarded && !storage.hasAllFilesAccess() && !prefs.getBoolean(PREF_ASKED_STORAGE, false)) {
            prefs.edit().putBoolean(PREF_ASKED_STORAGE, true).apply()
            main.postDelayed({ requestAllFilesAccess(force = false) }, 600)
        }
    }

    override fun onResume() {
        super.onResume()
        main.removeCallbacks(installUpdate); resumedNow = true
        webView?.onResume(); webView?.resumeTimers()
        goImmersive()
        if (held && !lowPower) setMode(fastMode)   // setup is holding the fast rate: back to it straight away
        // Permission may have been granted in Settings: switch to /sdcard/Alcove.
        if (storage.root != loadedRoot) {
            storage.ensureFiles()
            reloadUi(showToast = false)
        } else {
            val played = sessions.returned()
            js("window.odinOnResume && window.odinOnResume($played)")
        }
        startWatcher()
        main.removeCallbacks(autoSaves); main.postDelayed(autoSaves, 45_000)
    }

    /** An update you chose installs ~20 s into the next game you start from Alcove: the game stays on screen while
     *  Alcove is replaced, so Android never has to show another home screen (and emulators have finished reading
     *  their game files through Alcove by then). */
    private val installUpdate = Runnable { if (sessions.active && !resumedNow) updater.installArmed() }
    private var resumedNow = false

    override fun onStop() {
        super.onStop()
        if (sessions.active && updater.armed != null) main.postDelayed(installUpdate, 20_000)
    }

    override fun onPause() {
        super.onPause()
        resumedNow = false
        webView?.onPause(); webView?.pauseTimers()   // zero CPU while you're in a game
        main.removeCallbacks(slowDown); setMode(slowMode)
        stopWatcher()
        main.removeCallbacks(backupNow); Thread { backup.save() }.start()
        main.removeCallbacks(autoSaves)   // leaving (usually into a game): keep the backup current

        stickDir = null; main.removeCallbacks(stickRepeat)
        padDir = null; main.removeCallbacks(padRepeat)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
    }

    /** Home button pressed while we're already Home. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        js("window.odinOnHome && window.odinOnHome()")
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packageReceiver) }
        stopWatcher()
        webView?.destroy()
        super.onDestroy()
    }

    @Deprecated("Home launcher never finishes on back")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { sendInput("b") }

    private fun goImmersive() {
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ------------------------------------------------------------------ on-screen keyboard for the UI's own text fields
    private var imeShown = false
    private var imeWatching = false
    /** Search types straight into the UI's own field: raise the keyboard for it (a WebView won't for a script-focused field). */
    fun keyboard(show: Boolean) {
        val wv = webView ?: return
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java) ?: return
        if (!imeWatching) {   // tell the UI when the keyboard goes away by any route (back gesture, its own hide key)
            imeWatching = true
            window.decorView.setOnApplyWindowInsetsListener { v, insets ->
                val vis = insets.isVisible(WindowInsets.Type.ime())
                if (vis != imeShown) { imeShown = vis; js("window.odinOnKeyboard && window.odinOnKeyboard($vis)") }
                v.onApplyWindowInsets(insets)
            }
        }
        if (show) {
            // the WebView is normally unfocusable (controller input is routed by us); a keyboard needs a focused view,
            // so it becomes focusable only while you type. The page's focus reaches Android a beat later, so ask after that.
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)   // the keyboard overlays; nothing moves
            wv.isFocusable = true; wv.isFocusableInTouchMode = true; wv.requestFocus()
            // now that the WebView holds focus, the page focuses its field again so the WebView reports a text field,
            // and the keyboard connects to that
            js("window.odinKeyboardReady && window.odinKeyboardReady()")
            main.postDelayed({ imm.showSoftInput(wv, 0) }, 120)
        } else {
            imm.hideSoftInputFromWindow(wv.windowToken, 0)
            wv.clearFocus(); wv.isFocusable = false; wv.isFocusableInTouchMode = false
        }
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() {
        webView?.let { container.removeView(it); it.destroy() }
        val wv = object : WebView(this) {
            // While you type, the on-screen keyboard sees keys first and swallows controller buttons.
            // Take them before it does (left/right still move the text cursor; Back still just closes the keyboard).
            override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
                val c = event.keyCode
                if (isFocused && (KeyEvent.isGamepadButton(c) || c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_DPAD_CENTER))
                    return this@MainActivity.dispatchKeyEvent(event)
                return super.dispatchKeyEventPreIme(event)
            }
        }
        wv.setBackgroundColor(Color.BLACK)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.isFocusable = false              // we route all controller input ourselves
        wv.isFocusableInTouchMode = false
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false         // files are served via https://odin.local/ instead
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            textZoom = 100
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            offscreenPreRaster = true
        }
        wv.addJavascriptInterface(OdinBridge(this), "OdinBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? =
                if (req.url.host == HOST) try { serve(req.url, req.requestHeaders?.get("Range") ?: req.requestHeaders?.get("range")) } catch (e: Throwable) { Log.e(TAG, "serve ${req.url}", e); null } else null

            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean =
                req.url.host != HOST // keep the launcher on our own pages

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "WebView renderer gone (crash=${detail.didCrash()}), rebuilding")
                if (view == webView) { webView = null; container.removeView(view); view.destroy() }
                main.post { createWebView(); reloadUi(false) }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                Log.d(TAG, "js ${m.messageLevel()}: ${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                return true
            }
        }
        container.addView(wv, FrameLayout.LayoutParams(-1, -1))
        webView = wv
    }

    /** Serves https://odin.local/<path> straight from the UI folder (and /_icon/<pkg>.png app icons). */
    private fun serve(url: Uri, range: String? = null): WebResourceResponse {
        val path = url.path?.takeIf { it != "/" && it.isNotEmpty() } ?: "/index.html"
        if (path.startsWith("/_icon/")) {
            val bytes = apps.iconPng(path.removePrefix("/_icon/").removeSuffix(".png"))
            return if (bytes != null) WebResourceResponse("image/png", null, 200, "OK", mapOf("Cache-Control" to "max-age=86400"), ByteArrayInputStream(bytes))
            else WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        if (path.startsWith("/_img/")) {
            // /_img/<w>/… resized; /_img/<w>b[radius]/… resized and pre-blurred (low power mode's backgrounds: no live blur)
            val rest = path.removePrefix("/_img/"); val ws = rest.substringBefore('/'); val blur = if ('b' in ws) (ws.substringAfter('b').toIntOrNull() ?: -1) else 0; val w = ws.substringBefore('b').toIntOrNull() ?: 480
            val rel = Uri.decode(rest.substringAfter('/'))
            val src = if (rel.startsWith("_ext/")) storage.resolveExternal("/" + rel.removePrefix("_ext/")) else storage.resolve(rel)
            val img = src?.let { images.get(it, w, blur) }
            return if (img != null) WebResourceResponse(if (img.extension == "webp") "image/webp" else if (img.extension.lowercase() == "png") "image/png" else "image/jpeg", null, 200, "OK",
                mapOf("Cache-Control" to "max-age=31536000"), java.io.FileInputStream(img))
            else WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        val file = if (path.startsWith("/_ext/")) storage.resolveExternal(path.removePrefix("/_ext")) else storage.resolve(path)
        val headers = mapOf(
            "Cache-Control" to "no-store",
            "Access-Control-Allow-Origin" to "*"
        )
        if (file == null || !file.isFile) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers,
                ByteArrayInputStream("404 $path".toByteArray()))
        }
        val mime = when (file.extension.lowercase()) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs" -> "text/javascript"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }
        val enc = if (mime.startsWith("text/") || mime == "application/json") "utf-8" else null
        if (mime.startsWith("video/") || mime.startsWith("audio/")) {
            // The media player seeks with Range requests; answer them properly or clips won't start/loop.
            val len = file.length()
            val m = range?.let { Regex("""bytes=(\d*)-(\d*)""").find(it) }
            if (m != null) {
                val (a, b) = m.destructured
                val start = a.toLongOrNull() ?: (len - (b.toLongOrNull() ?: len)).coerceAtLeast(0)
                val end = (if (a.isEmpty()) len - 1 else b.toLongOrNull() ?: (len - 1)).coerceAtMost(len - 1)
                if (start >= len || start > end) return WebResourceResponse(mime, null, 416, "Range Not Satisfiable", mapOf("Content-Range" to "bytes */$len"), ByteArrayInputStream(ByteArray(0)))
                val count = end - start + 1
                val input = FileInputStream(file).apply { channel.position(start) }
                val bounded = object : java.io.InputStream() {
                    var left = count
                    override fun read(): Int = if (left <= 0) -1 else input.read().also { if (it >= 0) left-- }
                    override fun read(buf: ByteArray, off: Int, n: Int): Int {
                        if (left <= 0) return -1
                        val r = input.read(buf, off, minOf(n.toLong(), left).toInt()); if (r > 0) left -= r; return r
                    }
                    override fun available(): Int = minOf(left, Int.MAX_VALUE.toLong()).toInt()  // WebView derives Content-Length from this
                    override fun close() = input.close()
                }
                return WebResourceResponse(mime, null, 206, "Partial Content", headers + mapOf("Accept-Ranges" to "bytes",
                    "Content-Range" to "bytes $start-$end/$len"), bounded)
            }
            return WebResourceResponse(mime, null, 200, "OK", headers + mapOf("Accept-Ranges" to "bytes"), FileInputStream(file))
        }
        return WebResourceResponse(mime, enc, 200, "OK", headers, FileInputStream(file))
    }

    fun reloadUi(showToast: Boolean) {
        storage.ensureFiles() // restores any file you deleted
        loadedRoot = storage.root
        apps.invalidate()
        val wv = webView ?: return
        wv.clearCache(false)
        wv.loadUrl(BASE_URL + "index.html?t=" + SystemClock.uptimeMillis())
        if (showToast) Toast.makeText(this, "UI reloaded", Toast.LENGTH_SHORT).show()
        startWatcher()
    }

    fun js(code: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) webView?.evaluateJavascript(code, null)
        else main.post { webView?.evaluateJavascript(code, null) }
    }

    // ------------------------------------------------------------------ controller input

    /** `at` = when the press happened (wall clock, ms): lets the UI measure press-to-screen latency when asked to. */
    private fun sendInput(button: String, repeat: Boolean = false, at: Long = System.currentTimeMillis()) {
        js("window.odinInput && window.odinInput('$button', $repeat, $at)")
    }

    private fun mapKey(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> "up"
        KeyEvent.KEYCODE_DPAD_DOWN -> "down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "a"
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> "b"
        KeyEvent.KEYCODE_BUTTON_X -> "x"
        KeyEvent.KEYCODE_BUTTON_Y -> "y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "l1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "r1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "l2"
        KeyEvent.KEYCODE_BUTTON_R2 -> "r2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "l3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "r3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "select"
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> "start"
        else -> null
    }

    private val directional = setOf("up", "down", "left", "right")
    private var sawTriggerKeys = false
    private var holdFired = false
    private val holdEdit = Runnable { holdFired = true; sendInput("starthold") }
    private val holdReload = Runnable { holdFired = true; reloadUi(showToast = true) }
    private val holdReset = Runnable {
        holdFired = true
        storage.resetToDefaults()
        reloadUi(showToast = false)
        Toast.makeText(this, "UI files restored to defaults", Toast.LENGTH_LONG).show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        activity()
        val name = mapKey(event.keyCode) ?: return super.dispatchKeyEvent(event)
        if (name == "l2" || name == "r2") sawTriggerKeys = true

        // START / SELECT: short press → JS. Hold START → customize. Hold SELECT → native reload (then reset).
        if (name == "start" || name == "select") {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    holdFired = false
                    if (name == "start") main.postDelayed(holdEdit, HOLD_EDIT_MS)
                    else { main.postDelayed(holdReload, HOLD_RELOAD_MS); main.postDelayed(holdReset, HOLD_RESET_MS) }
                }
                KeyEvent.ACTION_UP -> {
                    main.removeCallbacks(holdEdit); main.removeCallbacks(holdReload); main.removeCallbacks(holdReset)
                    if (!holdFired) sendInput(name)
                }
            }
            return true
        }

        // D-pad: our own repeat with the same easing-in acceleration as the stick (Android's repeat is a flat 20/s).
        if (name in directional) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    main.removeCallbacks(padRepeat); padDir = name; padSince = SystemClock.uptimeMillis()
                    sendInput(name, at = wallTime(event.eventTime)); main.postDelayed(padRepeat, REPEAT_FIRST_MS)
                }
                KeyEvent.ACTION_UP -> if (padDir == name) { padDir = null; main.removeCallbacks(padRepeat) }
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) sendInput(name, at = wallTime(event.eventTime))
        return true
    }

    /** An event's uptime stamp → wall-clock ms (what the WebView's Date.now() uses). */
    private fun wallTime(uptime: Long) = System.currentTimeMillis() - (SystemClock.uptimeMillis() - uptime)

    private var padDir: String? = null
    private var padSince = 0L
    private val padRepeat = object : Runnable {
        override fun run() {
            val d = padDir ?: return
            sendInput(d, repeat = true)
            main.postDelayed(this, repeatGap(SystemClock.uptimeMillis() - padSince, 1f))
        }
    }
    /** Held longer → faster: 85 ms between steps at first, easing down to ~40 ms after about two seconds. */
    private fun repeatGap(held: Long, mag: Float): Long {
        val accel = (1f - (held - 600).coerceIn(0, 1800) / 1800f * 0.55f) * (1.25f - mag.coerceIn(0.55f, 1f) * 0.25f)
        return (REPEAT_NEXT_MS * accel).toLong().coerceAtLeast(35L)
    }

    // Left stick / hat → directional presses with auto-repeat
    private var stickDir: String? = null
    private var ltDown = false
    private var rtDown = false
    private var stickSince = 0L
    private var stickMag = 0f
    /** Analog acceleration: the longer and further you push, the faster it scrolls (95 ms → 35 ms). */
    private val stickRepeat = object : Runnable {
        override fun run() {
            val d = stickDir ?: return
            sendInput(d, repeat = true)
            main.postDelayed(this, repeatGap(SystemClock.uptimeMillis() - stickSince, stickMag))
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        activity()
        val isJoy = ev.isFromSource(InputDevice.SOURCE_JOYSTICK) || ev.isFromSource(InputDevice.SOURCE_GAMEPAD)
        if (!isJoy || ev.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(ev)

        val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val sx = ev.getAxisValue(MotionEvent.AXIS_X)
        val sy = ev.getAxisValue(MotionEvent.AXIS_Y)
        val (x, y) = if (abs(hx) > 0.5f || abs(hy) > 0.5f) hx to hy else sx to sy
        stickMag = maxOf(abs(x), abs(y))

        val dir = when {
            abs(x) < STICK_DEADZONE && abs(y) < STICK_DEADZONE -> null
            abs(x) >= abs(y) -> if (x > 0) "right" else "left"
            else -> if (y > 0) "down" else "up"
        }
        if (dir != stickDir) {
            main.removeCallbacks(stickRepeat)
            stickDir = dir
            if (dir != null) {
                stickSince = SystemClock.uptimeMillis()
                sendInput(dir)
                main.postDelayed(stickRepeat, REPEAT_FIRST_MS)
            }
        }

        // Analog triggers, only if the device doesn't also send L2/R2 key events.
        if (!sawTriggerKeys) {
            val lt = maxOf(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rt = maxOf(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
            if (!ltDown && lt > 0.6f) { ltDown = true; sendInput("l2") } else if (ltDown && lt < 0.3f) ltDown = false
            if (!rtDown && rt > 0.6f) { rtDown = true; sendInput("r2") } else if (rtDown && rt < 0.3f) rtDown = false
        }
        return true
    }

    // ------------------------------------------------------------------ custom art

    @Suppress("DEPRECATION")
    fun pickImage(id: String, kind: String) {
        pendingArtId = id
        pendingArtKind = kind
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        runCatching { startActivityForResult(intent, REQ_PICK_ART) }
            .onFailure { Toast.makeText(this, "No image picker available", Toast.LENGTH_SHORT).show() }
    }

    @Deprecated("Plain Activity on purpose (no AndroidX)")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_ART) return
        val id = pendingArtId ?: return
        val kind = pendingArtKind
        pendingArtId = null
        val uri = data?.data
        val q = JSONObject.quote(id); val qk = JSONObject.quote(kind)
        if (resultCode != RESULT_OK || uri == null) { js("window.odinOnArtPicked && window.odinOnArtPicked($q, $qk, null)"); return }
        Thread {
            val url = runCatching {
                if (kind == "wallpaper") saveImage(uri, File(storage.root, "wallpapers"), "wallpaper", 2560)
                else {
                    val name = "${safeName(id)}-$kind"
                    val u = saveImage(uri, storage.artDir, name, if (kind == "hero") 2560 else 1920)
                    if (kind == "boxart") storage.deleteArt(id)
                    UiStorage.IMAGE_EXTS.map { File(storage.artDir, "$name.$it") }.firstOrNull { it.isFile }?.let { f ->
                        db.putMedia(id, "custom_$kind", "${UiStorage.ART_DIR}/${f.name}", "custom")
                    }
                    u
                }
            }.onFailure { Log.e(TAG, "image import failed", it) }.getOrNull()
            runOnUiThread {
                if (url == null) Toast.makeText(this, "Couldn't import that image", Toast.LENGTH_SHORT).show()
                js("window.odinOnArtPicked && window.odinOnArtPicked($q, $qk, ${if (url != null) JSONObject.quote(url) else "null"})")
            }
        }.start()
    }

    /** Decode (downscaled), re-encode as .jpg (or .png with transparency), return its URL. */
    private fun saveImage(uri: Uri, dir: File, name: String, maxPx: Int, clear: () -> Unit = {}): String {
        val src = ImageDecoder.createSource(contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width; val h = info.size.height
            val scale = minOf(1f, maxPx.toFloat() / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        dir.mkdirs()
        clear()
        UiStorage.IMAGE_EXTS.forEach { File(dir, "$name.$it").delete() }
        val png = bmp.hasAlpha()
        val out = File(dir, "$name.${if (png) "png" else "jpg"}")
        out.outputStream().use {
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
        }
        bmp.recycle()
        return storage.urlFor(out)
    }

    // ------------------------------------------------------------------ backup

    private val backupNow = Runnable { Thread { backup.save() }.start() }

    /** Weekly save backup (Settings › System › Save backups): a little while after you come back, if it's been a week. */
    private val autoSaves = Runnable {
        val on = storage.readJson(UiStorage.SETTINGS)?.optBoolean("autoSaveBackup", true) ?: true
        if (!on || saves.busy || !storage.hasAllFilesAccess() || !getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("setupDone", false)) return@Runnable
        if (System.currentTimeMillis() - saves.lastBackupAt() < 7 * 86_400_000L) return@Runnable
        val states = storage.readJson(UiStorage.SETTINGS)?.optBoolean("backupStates", false) ?: false
        Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val r = saves.backup(states) { _, _ -> }
            if (r.optBoolean("ok")) js("window.odinOnSaveBackup && window.odinOnSaveBackup(${JSONObject.quote(r.toString())}, true)")
        }.apply { name = "save-backup" }.start()
    }
    /** Something you chose changed (a favourite, a rename, an emulator): save the backup once things go quiet. */
    fun backupSoon() { main.removeCallbacks(backupNow); main.postDelayed(backupNow, 3000) }

    // ------------------------------------------------------------------ library

    @Volatile private var scanBusy = false

    /** discover = Smart Scan: find ROM folders on every volume first and add them to settings. */
    fun startScan(discover: Boolean) {
        if (scanBusy) return
        scanBusy = true
        Thread {
            try {
                if (discover) {
                    var last = 0L
                    val found = library.discover { dir ->
                        val now = SystemClock.uptimeMillis()
                        if (now - last > 150) { last = now; js("window.odinOnScanProgress && window.odinOnScanProgress(-1, ${JSONObject.quote(dir)})") }
                    }
                    val folders = library.addFolders(found)
                    js("window.odinOnFoldersChanged && window.odinOnFoldersChanged(${org.json.JSONArray(folders)})")
                }
                library.pruneFolders()?.let { js("window.odinOnFoldersChanged && window.odinOnFoldersChanged(${org.json.JSONArray(it)})") }
                backup.restoreIfFresh()   // file access was only just granted (first run after a reinstall)
                apps.invalidate()
                val n = runCatching {
                    library.scan { found, dir -> js("window.odinOnScanProgress && window.odinOnScanProgress($found, ${JSONObject.quote(dir)})") }
                }.onFailure { Log.e(TAG, "scan failed", it) }.getOrDefault(-1)
                js("window.odinOnLibraryChanged && window.odinOnLibraryChanged($n)")
            } finally { scanBusy = false }
        }.apply { name = "rom-scan"; start() }
    }

    /** Installed from scratch (not an update) and setup not yet finished here. Settings live on shared storage and
     *  survive an uninstall, so "onboarded" alone would skip setup after a reinstall. */
    fun isFreshInstall(): Boolean {
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("setupDone", false)) return false
        val pi = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull() ?: return false
        return pi.firstInstallTime == pi.lastUpdateTime
    }
    fun markSetupDone() = getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("setupDone", true).apply()

    /** After a reinstall the database is empty but the artwork is still in Alcove/media: link it again instead of
     *  downloading it all over. Folders are media/<source>/<item id>/<kind>.<ext> (libretro art is found by name). */
    private fun relinkArt() {
        if (db.allMedia().isNotEmpty()) return
        val sources = mapOf("tgdb" to "thegamesdb", "recompa" to "recompa", "sgdb" to "steamgriddb", "ss" to "screenscraper")
        var n = 0
        for ((dir, source) in sources) File(storage.mediaDir, dir).listFiles { f -> f.isDirectory }?.forEach { item ->
            item.listFiles { f -> f.isFile && f.length() > 0 }?.forEach { f ->
                val kind = f.nameWithoutExtension
                if (kind.isNotEmpty() && kind != "video") { db.putMedia(item.name, kind, f.absolutePath.removePrefix(storage.root.absolutePath).trimStart('/'), source); n++ }
            }
        }
        if (n > 0) Log.i(TAG, "relinked $n pictures already on disk")
    }

    /** v1 → v2: import history.json play stats and favorites into the database once. */
    private fun migrateV1() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean("migratedV2", false)) return
        File(storage.dataDir, "history.json").takeIf { it.isFile }?.let { f ->
            runCatching { db.importLegacyHistory(JSONObject(f.readText())) }
            f.renameTo(File(storage.dataDir, "history.v1.json"))
        }
        storage.readJson(UiStorage.SETTINGS)?.optJSONArray("favorites").strings().forEach { db.setFlag(it, "favorite", true) }
        prefs.edit().putBoolean("migratedV2", true).apply()
    }

    /** Ask for the display's highest refresh rate (120 Hz on the Odin 3) for this window. */
    // Refresh rate follows use: the fastest mode while you're interacting, the slowest once nothing has
    // happened for a few seconds. A still screen at 120 Hz costs real battery for nothing.
    private var fastMode = 0; private var slowMode = 0; private var curMode = 0
    private val slowDown = Runnable { setMode(slowMode) }
    private fun requestHighRefreshRate() {
        val d = display ?: return
        val same = d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth && it.physicalHeight == d.mode.physicalHeight }
        fastMode = same.maxByOrNull { it.refreshRate }?.modeId ?: return
        slowMode = same.filter { it.refreshRate >= 59f }.minByOrNull { it.refreshRate }?.modeId ?: fastMode
        setMode(slowMode)
    }
    private fun setMode(id: Int) {
        if (id == 0 || id == curMode) return
        curMode = id
        window.attributes = window.attributes.apply { preferredDisplayModeId = id }
    }
    /** Any input: go fast now, drop back after 4 s of quiet (not while something long is animating; see holdRefresh). */
    private fun activity() {
        if (!lowPower) setMode(fastMode)
        main.removeCallbacks(slowDown); if (!held) main.postDelayed(slowDown, 4000)
        main.removeCallbacks(reportHz); main.postDelayed(reportHz, 250)
    }

    /** The rate animations actually run at: the display's rate while boosted. It's 60 when the system caps the
     *  refresh rate (or the screen can't go faster), and the UI then uses motion tuned for 60 Hz. Never reported
     *  from the idle drop to 60, which isn't when anything moves. */
    var animHz = 0f; private set

    /** While held, the refresh rate doesn't change at all (whatever it is now stays), so nothing flickers mid-animation;
     *  on release it drops back after the usual quiet. */
    private var held = false
    fun holdRefresh(on: Boolean) {
        held = on
        main.removeCallbacks(slowDown)
        if (on && !lowPower) { setMode(fastMode); main.removeCallbacks(reportHz); main.postDelayed(reportHz, 250) }   // switch once, up front, then hold
        if (!on) main.postDelayed(slowDown, 4000)
    }

    /** Low power mode (the UI decides: weak GPU, Battery Saver, or the setting): stay at the low refresh rate. */
    private var lowPower = false
    fun setLowPower(on: Boolean) {
        if (on == lowPower) return
        lowPower = on
        if (on) { main.removeCallbacks(slowDown); setMode(slowMode) }
    }
    private val reportHz = Runnable {
        val hz = refreshRate()
        if (kotlin.math.abs(hz - animHz) > 1f) { animHz = hz; js("window.odinHz && window.odinHz(${hz.toInt()})") }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { activity(); return super.dispatchTouchEvent(ev) }

    fun refreshRate(): Float = display?.refreshRate ?: 60f

    private val vibrator by lazy { getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator }
    /** Light haptic feedback: tick (move), click (select), heavy (launch). */
    fun haptic(kind: String) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val effect = when (kind) {
            "click" -> android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK)
            "heavy" -> android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_HEAVY_CLICK)
            else -> android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_TICK)
        }
        runCatching { v.vibrate(effect) }
    }

    fun promptText(reqId: String, title: String, value: String, secret: Boolean) {
        val input = android.widget.EditText(this).apply {
            setText(value); setSelection(text.length); isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                if (secret) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }
        val q = JSONObject.quote(reqId)
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> js("window.odinOnText && window.odinOnText($q, ${JSONObject.quote(input.text.toString())})") }
            .setNegativeButton("Cancel") { _, _ -> js("window.odinOnText && window.odinOnText($q, null)") }
            .setOnCancelListener { js("window.odinOnText && window.odinOnText($q, null)") }
            .show()
        input.requestFocus()
    }

    /** Run on the main thread and wait for the result (for bridge calls that must start activities). */
    fun <T> runOnUiThreadBlocking(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = java.util.concurrent.CountDownLatch(1)
        var result: Result<T>? = null
        main.post { result = runCatching(block); latch.countDown() }
        if (!latch.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw IllegalStateException("UI thread timeout")
        @Suppress("UNCHECKED_CAST")
        return result!!.getOrThrow() as T
    }

    fun isDefaultHome(): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == packageName
    }

    // ------------------------------------------------------------------ storage permission

    @Suppress("DEPRECATION")
    fun requestAllFilesAccess(force: Boolean) {
        if (storage.hasAllFilesAccess()) {
            if (force) Toast.makeText(this, "All files access already granted", Toast.LENGTH_SHORT).show()
            return
        }
        if (!force) Toast.makeText(this, "Allow \"All files access\" so Alcove can find your games", Toast.LENGTH_LONG).show()   // (setup explains it itself)
        val perApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
        runCatching { startActivityForResult(perApp, REQ_ALL_FILES) }
            .recoverCatching { startActivityForResult(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_ALL_FILES) }
    }

    // ------------------------------------------------------------------ live file watcher

    private var observer: FileObserver? = null
    @Volatile private var suppressUntil = 0L
    private val watchedExt = setOf("html", "css", "js", "json")
    private val debouncedReload = Runnable { reloadUi(showToast = true) }

    /** Called before the bridge writes a file so our own saves don't trigger a reload. */
    fun suppressWatcher() { suppressUntil = SystemClock.uptimeMillis() + 1500 }

    private fun startWatcher() {
        stopWatcher()
        val dir = storage.root
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO
        observer = object : FileObserver(dir, mask) {
            override fun onEvent(event: Int, path: String?) {
                val p = path ?: return
                if (p.startsWith(".") || p.endsWith(".tmp")) return
                if (p.substringAfterLast('.', "").lowercase() !in watchedExt) return
                if (SystemClock.uptimeMillis() < suppressUntil) return
                main.removeCallbacks(debouncedReload)
                main.postDelayed(debouncedReload, 450)
            }
        }.also { it.startWatching() }
    }

    private fun stopWatcher() {
        observer?.stopWatching(); observer = null
        main.removeCallbacks(debouncedReload)
    }

    // ------------------------------------------------------------------ install / uninstall

    private val notifyAppsChanged = Runnable { js("window.odinOnAppsChanged && window.odinOnAppsChanged()") }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            i.data?.schemeSpecificPart?.let { apps.invalidatePackage(it) } ?: apps.invalidate()
            main.removeCallbacks(notifyAppsChanged)
            main.postDelayed(notifyAppsChanged, 400)
        }
    }

    private fun registerPackageReceiver() {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(packageReceiver, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(packageReceiver, f)
    }
}
