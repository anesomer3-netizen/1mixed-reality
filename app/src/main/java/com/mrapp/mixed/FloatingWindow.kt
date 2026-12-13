package com.mrapp.mixed

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

private const val MP = ViewGroup.LayoutParams.MATCH_PARENT
private const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

interface WindowHost {
    fun rootWidth(): Int
    fun showCustomView(view: View, cb: WebChromeClient.CustomViewCallback)
    fun hideCustomView()
    fun onWindowClosed(w: FloatingWindow)
}

/**
 * نافذة عائمة: شريط علوي شفاف (مقبض + أزرار) ومحتوى ويب.
 * الحركة بالتحويل فقط (translation / scale / rotation) كي تبقى 60 إطاراً.
 * تغيير الحجم الحقيقي (layout) يحدث مرة واحدة عند رفع الإصبع.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled", "ClickableViewAccessibility")
class FloatingWindow(
    ctx: Context,
    private val host: WindowHost,
    url: String
) : FrameLayout(ctx) {

    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    val stripPx = dp(30)
    val web = WebView(ctx)
    private val strip = FrameLayout(ctx)
    private val chrome = FrameLayout(ctx)
    private val resizeHandle = TextView(ctx)

    /** اتجاه الانحناء: غيّر الإشارة إلى +1 لو بدا الانحناء معكوساً */
    private val curveSign = -1f
    var curve = 26f

    private val fade = Runnable { chrome.animate().alpha(0f).setDuration(400).start() }

    init {
        clipChildren = false
        cameraDistance = 9000f * density

        configureWeb(url)
        addView(web, LayoutParams(MP, MP).apply { topMargin = stripPx })

        addView(strip, LayoutParams(MP, stripPx))
        strip.addView(chrome, LayoutParams(MP, MP))
        buildChrome()
        setupDrag()

        buildResizeHandle()
        showChrome()
    }

    // ---------- المحتوى ----------
    private fun configureWeb(url: String) {
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        // إزالة علامة WebView كي لا تحجب بعض المواقع الدخول
        s.userAgentString = s.userAgentString
            .replace("; wv", "")
            .replace(Regex("Version/\\d+\\.\\d+ "), "")
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.setBackgroundColor(Color.BLACK)
        web.webViewClient = WebViewClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) host.showCustomView(view, callback)
            }

            override fun onHideCustomView() {
                host.hideCustomView()
            }
        }
        web.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, dp(20).toFloat())
            }
        }
        web.clipToOutline = true
        web.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                bringToFront()
                showChrome()
            }
            false
        }
        web.loadUrl(url)
    }

    // ---------- الشريط الشفاف ----------
    private fun glyph(text: String, onClick: () -> Unit): TextView = TextView(context).apply {
        this.text = text
        textSize = 16f
        setTextColor(Color.argb(210, 255, 255, 255))
        setShadowLayer(4f, 0f, 1f, Color.BLACK)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(34), MP)
        setOnClickListener {
            showChrome()
            onClick()
        }
    }

    private fun buildChrome() {
        val pill = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(3).toFloat()
                setColor(Color.argb(130, 255, 255, 255))
            }
        }
        chrome.addView(pill, LayoutParams(dp(44), dp(5)).apply { gravity = Gravity.CENTER })

        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(glyph("−") { resizeBy(0.87f) })
        buttons.addView(glyph("+") { resizeBy(1.15f) })
        buttons.addView(glyph("✕") { host.onWindowClosed(this) })
        chrome.addView(buttons, LayoutParams(WC, MP).apply { gravity = Gravity.RIGHT })
    }

    private fun showChrome() {
        removeCallbacks(fade)
        chrome.animate().cancel()
        chrome.alpha = 1f
        postDelayed(fade, 3500)
    }

    // ---------- السحب ----------
    private fun setupDrag() {
        var downX = 0f
        var downY = 0f
        var startTx = 0f
        var startTy = 0f
        strip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    bringToFront()
                    showChrome()
                    downX = e.rawX
                    downY = e.rawY
                    startTx = translationX
                    startTy = translationY
                }
                MotionEvent.ACTION_MOVE -> {
                    translationX = startTx + (e.rawX - downX)
                    translationY = startTy + (e.rawY - downY)
                    applyCurve()
                }
            }
            true
        }
    }

    // ---------- تغيير الحجم من الزاوية السفلية اليسرى ----------
    private fun buildResizeHandle() {
        resizeHandle.text = "◣"
        resizeHandle.textSize = 14f
        resizeHandle.gravity = Gravity.CENTER
        resizeHandle.setTextColor(Color.argb(120, 255, 255, 255))
        addView(resizeHandle, LayoutParams(dp(44), dp(44)).apply {
            gravity = Gravity.BOTTOM or Gravity.LEFT
        })

        var x0 = 0f
        var w0 = 1f
        var h0 = 1f
        var scale = 1f
        resizeHandle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    bringToFront()
                    x0 = e.rawX
                    w0 = width.toFloat()
                    h0 = height.toFloat()
                    pivotX = w0
                    pivotY = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    scale = ((w0 - (e.rawX - x0)) / w0).coerceIn(0.4f, 2.2f)
                    scaleX = scale
                    scaleY = scale
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val newW = (w0 * scale).toInt()
                    val newH = (h0 * scale).toInt()
                    val lp = layoutParams
                    lp.width = newW
                    lp.height = newH
                    layoutParams = lp
                    translationX += w0 - newW
                    scaleX = 1f
                    scaleY = 1f
                    pivotX = newW / 2f
                    pivotY = newH / 2f
                    scale = 1f
                    applyCurve()
                }
            }
            true
        }
    }

    /** تكبير/تصغير بالأزرار حول المركز (تغيير layout مرة واحدة) */
    private fun resizeBy(f: Float) {
        val newW = (width * f).toInt().coerceIn(dp(220), dp(1400))
        val newH = (height * f).toInt().coerceIn(dp(160), dp(900))
        translationX -= (newW - width) / 2f
        translationY -= (newH - height) / 2f
        val lp = layoutParams
        lp.width = newW
        lp.height = newH
        layoutParams = lp
        pivotX = newW / 2f
        pivotY = newH / 2f
        applyCurve()
    }

    // ---------- الانحناء ----------
    fun applyCurve() {
        val rw = host.rootWidth().toFloat()
        if (rw <= 0f) return
        val w = if (width > 0) width else layoutParams.width
        val cx = translationX + w * scaleX / 2f
        val t = ((cx - rw / 2f) / (rw / 2f)).coerceIn(-1f, 1f)
        rotationY = curveSign * t * curve
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        pivotX = w / 2f
        pivotY = h / 2f
        applyCurve()
    }

    fun destroy() {
        removeCallbacks(fade)
        web.stopLoading()
        removeView(web)
        web.destroy()
    }
}
