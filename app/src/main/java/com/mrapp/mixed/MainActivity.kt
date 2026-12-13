package com.mrapp.mixed

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private const val MP = ViewGroup.LayoutParams.MATCH_PARENT
private const val WC = ViewGroup.LayoutParams.WRAP_CONTENT
private const val MAX_WINDOWS = 4

private data class AppItem(val name: String, val glyph: String, val url: String)

private val APPS = listOf(
    AppItem("يوتيوب", "▶", "https://m.youtube.com"),
    AppItem("ChatGPT", "◎", "https://chatgpt.com"),
    AppItem("Claude", "✻", "https://claude.ai"),
    AppItem("Gemini", "✦", "https://gemini.google.com"),
    AppItem("واتساب", "✆", "https://web.whatsapp.com"),
    AppItem("انستجرام", "◉", "https://www.instagram.com"),
    AppItem("تيك توك", "♪", "https://www.tiktok.com"),
    AppItem("متصفح", "◍", "https://www.google.com")
)

class MainActivity : AppCompatActivity(), WindowHost {

    private lateinit var root: FrameLayout
    private var permView: View? = null
    private var permButton: Button? = null
    private var permanentlyDenied = false

    private var mainBuilt = false
    private var world: FrameLayout? = null
    private var launcherBar: View? = null
    private var fpsView: TextView? = null
    private var fpsOn = false
    private var frames = 0
    private var lastT = 0L

    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private val hideLauncher = Runnable {
        launcherBar?.animate()?.alpha(0f)?.setDuration(300)?.withEndAction {
            launcherBar?.visibility = View.GONE
        }?.start()
    }

    private val fpsCallback = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            frames++
            if (lastT == 0L) lastT = t
            if (t - lastT >= 1_000_000_000L) {
                fpsView?.text = "$frames fps"
                frames = 0
                lastT = t
            }
            if (fpsOn) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrs
        }
        root = FrameLayout(this)
        root.layoutDirection = View.LAYOUT_DIRECTION_LTR
        root.setBackgroundColor(Color.BLACK)
        setContentView(root)
        enterImmersive()
        route()
    }

    override fun onResume() {
        super.onResume()
        enterImmersive()
        route() // عند الرجوع من إعدادات الصلاحيات
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    // ------------------------------------------------------------------
    // الصلاحيات
    // ------------------------------------------------------------------
    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun route() {
        if (hasCamera()) {
            permView?.let { root.removeView(it) }
            permView = null
            if (!mainBuilt) buildMain()
        } else if (permView == null && !mainBuilt) {
            showPermissionScreen()
        }
    }

    private fun showPermissionScreen() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B1220"))
            setPadding(dp(32), dp(16), dp(32), dp(16))
        }
        val logo = ImageView(this).apply { setImageResource(R.drawable.ic_logo) }
        box.addView(logo, LinearLayout.LayoutParams(dp(110), dp(110)))
        box.addView(TextView(this).apply {
            text = "الواقع المختلط"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "يحتاج التطبيق إلى إذن الكاميرا ليعرض العالم الحقيقي خلف النوافذ. الكاميرا تُستخدم للعرض فقط."
            textSize = 15f
            setTextColor(Color.argb(200, 255, 255, 255))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(18))
        })
        val b = Button(this).apply {
            text = "السماح بالكاميرا"
            setOnClickListener { onPermissionButton() }
        }
        permButton = b
        box.addView(b, LinearLayout.LayoutParams(dp(260), WC))
        permView = box
        root.addView(box, FrameLayout.LayoutParams(MP, MP))
    }

    private fun onPermissionButton() {
        if (permanentlyDenied) {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code != 1) return
        if (hasCamera()) {
            route()
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            // رُفض نهائياً: الزر يفتح إعدادات التطبيق مباشرة
            permanentlyDenied = true
            permButton?.text = "فتح الإعدادات لتفعيل الكاميرا"
        }
    }

    // ------------------------------------------------------------------
    // الشاشة الرئيسية
    // ------------------------------------------------------------------
    @SuppressLint("ClickableViewAccessibility")
    private fun buildMain() {
        mainBuilt = true
        val preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            setBackgroundColor(Color.BLACK)
        }
        root.addView(preview, FrameLayout.LayoutParams(MP, MP))

        val w = FrameLayout(this)
        w.setOnClickListener { showLauncher() }
        w.setOnLongClickListener {
            toggleFps()
            true
        }
        world = w
        root.addView(w, FrameLayout.LayoutParams(MP, MP))

        buildLauncher()

        fpsView = TextView(this).apply {
            setTextColor(Color.argb(200, 255, 255, 255))
            textSize = 11f
            setShadowLayer(3f, 0f, 1f, Color.BLACK)
            visibility = View.GONE
        }
        root.addView(fpsView, FrameLayout.LayoutParams(WC, WC).apply {
            gravity = Gravity.BOTTOM or Gravity.LEFT
            leftMargin = dp(12)
            bottomMargin = dp(8)
        })

        val hint = TextView(this).apply {
            text = "المس الشاشة لفتح التطبيقات"
            setTextColor(Color.argb(220, 255, 255, 255))
            textSize = 13f
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        root.addView(hint, FrameLayout.LayoutParams(WC, WC).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(20)
        })
        hint.animate().alpha(0f).setStartDelay(4000).setDuration(800).start()

        startCamera(preview)
        showLauncher()
    }

    private fun startCamera(preview: PreviewView) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val p = Preview.Builder().build()
                p.setSurfaceProvider(preview.surfaceProvider)
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, p)
            } catch (e: Exception) {
                Toast.makeText(this, "تعذّر فتح الكاميرا: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ------------------------------------------------------------------
    // قائمة التطبيقات الشفافة
    // ------------------------------------------------------------------
    private fun buildLauncher() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        for (app in APPS) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(2), dp(6), dp(2))
            }
            val circle = TextView(this).apply {
                text = app.glyph
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(34, 255, 255, 255))
                    setStroke(dp(1), Color.argb(90, 255, 255, 255))
                }
            }
            item.addView(circle, LinearLayout.LayoutParams(dp(46), dp(46)))
            item.addView(TextView(this).apply {
                text = app.name
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(Color.argb(230, 255, 255, 255))
                setShadowLayer(3f, 0f, 1f, Color.BLACK)
            })
            item.setOnClickListener {
                openWindow(app)
                scheduleHideLauncher(1500)
            }
            row.addView(item)
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        launcherBar = scroll
        root.addView(scroll, FrameLayout.LayoutParams(WC, WC).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
        })
    }

    private fun showLauncher() {
        val bar = launcherBar ?: return
        bar.removeCallbacks(hideLauncher)
        bar.animate().cancel()
        bar.visibility = View.VISIBLE
        bar.alpha = 1f
        scheduleHideLauncher(5000)
    }

    private fun scheduleHideLauncher(ms: Long) {
        launcherBar?.removeCallbacks(hideLauncher)
        launcherBar?.postDelayed(hideLauncher, ms)
    }

    // ------------------------------------------------------------------
    // النوافذ
    // ------------------------------------------------------------------
    private fun openWindow(app: AppItem) {
        val w = world ?: return
        val rw = root.width
        val rh = root.height
        if (rw == 0 || rh == 0) return
        if (w.childCount >= MAX_WINDOWS) {
            (w.getChildAt(0) as? FloatingWindow)?.let { onWindowClosed(it) }
            Toast.makeText(this, "الحد الأقصى $MAX_WINDOWS نوافذ، أُغلقت الأقدم", Toast.LENGTH_SHORT).show()
        }
        val n = w.childCount
        val cw = (rw * 0.55f).toInt()
        val ch = (rh * 0.72f).toInt()
        val win = FloatingWindow(this, this, app.url)
        val lp = FrameLayout.LayoutParams(cw, ch + win.stripPx)
        win.translationX = (rw - cw) / 2f + n * dp(26)
        win.translationY = dp(60).toFloat() + n * dp(18)
        w.addView(win, lp)
        win.applyCurve()
    }

    override fun rootWidth(): Int = root.width

    override fun onWindowClosed(w: FloatingWindow) {
        world?.removeView(w)
        w.destroy()
    }

    override fun showCustomView(view: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            cb.onCustomViewHidden()
            return
        }
        customView = view
        customCb = cb
        view.setBackgroundColor(Color.BLACK)
        root.addView(view, FrameLayout.LayoutParams(MP, MP))
    }

    override fun hideCustomView() {
        val v = customView ?: return
        root.removeView(v)
        customView = null
        customCb?.onCustomViewHidden()
        customCb = null
    }

    // ------------------------------------------------------------------
    // عدّاد الإطارات (ضغط مطوّل على الخلفية)
    // ------------------------------------------------------------------
    private fun toggleFps() {
        fpsOn = !fpsOn
        fpsView?.visibility = if (fpsOn) View.VISIBLE else View.GONE
        if (fpsOn) {
            frames = 0
            lastT = 0L
            Choreographer.getInstance().postFrameCallback(fpsCallback)
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (customView != null) {
            hideCustomView()
            return
        }
        val w = world
        if (w != null && w.childCount > 0) {
            val top = w.getChildAt(w.childCount - 1) as FloatingWindow
            if (top.web.canGoBack()) top.web.goBack() else onWindowClosed(top)
            return
        }
        super.onBackPressed()
    }
}
