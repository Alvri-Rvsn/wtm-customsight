package com.example.overlaybutton

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import kotlin.math.roundToInt

class OverlayService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private lateinit var imageView: ImageView
    private lateinit var panel: LinearLayout
    private lateinit var panelParams: LP
    private lateinit var handle: TextView
    private lateinit var toggleButton: Button
    private lateinit var zoomOutButton: Button
    private lateinit var zoomInButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("cfg", Context.MODE_PRIVATE) }
    private var expanded = true
    private var dragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0

    private val dimPanel = Runnable {
        if (::panel.isInitialized && expanded && !dragging) panel.alpha = 0.38f
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applySettings()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        imageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        val imageParams = LP(
            LP.MATCH_PARENT, LP.MATCH_PARENT, LP.TYPE_ACCESSIBILITY_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(imageView, imageParams)

        buildControlPanel()
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        applySettings()
        scheduleDim()
    }

    private fun buildControlPanel() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(0xAA20242B.toInt())
            alpha = 1f
        }

        handle = TextView(this).apply {
            text = "⋮⋮"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnTouchListener { _, event -> handleTouch(event) }
            setOnClickListener { if (!dragging) toggleCollapsed() }
        }

        toggleButton = makeButton("Sight") {
            val visible = !prefs.getBoolean("visible", false)
            prefs.edit().putBoolean("visible", visible).apply()
            scheduleDim()
        }
        zoomOutButton = makeButton("−") { adjustScale(-10) }
        zoomInButton = makeButton("+") { adjustScale(10) }

        panel.addView(handle)
        panel.addView(toggleButton)
        panel.addView(zoomOutButton)
        panel.addView(zoomInButton)

        panelParams = LP(
            LP.WRAP_CONTENT, LP.WRAP_CONTENT, LP.TYPE_ACCESSIBILITY_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("panel_x", dp(12))
            y = prefs.getInt("panel_y", dp(180))
        }
        wm.addView(panel, panelParams)
        updatePanelMode()
    }

    private fun makeButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        minWidth = 0
        minimumWidth = 0
        setPadding(8, 0, 8, 0)
        setOnClickListener {
            panel.alpha = 1f
            action()
            scheduleDim()
        }
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                downRawX = event.rawX
                downRawY = event.rawY
                startX = panelParams.x
                startY = panelParams.y
                handler.removeCallbacks(dimPanel)
                panel.alpha = 1f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (kotlin.math.abs(dx) > 5f || kotlin.math.abs(dy) > 5f) dragging = true
                if (dragging) {
                    panelParams.x = (startX + dx).roundToInt().coerceIn(0, resources.displayMetrics.widthPixels - dp(52))
                    panelParams.y = (startY + dy).roundToInt().coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(panel, panelParams) }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    prefs.edit().putInt("panel_x", panelParams.x).putInt("panel_y", panelParams.y).apply()
                    dockToNearestEdge()
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    toggleCollapsed()
                }
                scheduleDim()
                return true
            }
        }
        return true
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun dockToNearestEdge() {
        val screenWidth = resources.displayMetrics.widthPixels
        val panelWidth = panel.width
        panelParams.x = if (panelParams.x + panelWidth / 2 < screenWidth / 2) 0
                        else (screenWidth - panelWidth).coerceAtLeast(0)
        prefs.edit().putInt("panel_x", panelParams.x).apply()
        runCatching { wm.updateViewLayout(panel, panelParams) }
    }

    private fun toggleCollapsed() {
        expanded = !expanded
        updatePanelMode()
        scheduleDim()
    }

    private fun updatePanelMode() {
        if (!::panel.isInitialized) return
        toggleButton.visibility = if (expanded) View.VISIBLE else View.GONE
        zoomOutButton.visibility = if (expanded) View.VISIBLE else View.GONE
        zoomInButton.visibility = if (expanded) View.VISIBLE else View.GONE
        handle.text = if (expanded) "⋮⋮" else "‹"
        panel.alpha = 1f
        runCatching { wm.updateViewLayout(panel, panelParams) }
    }

    private fun scheduleDim() {
        handler.removeCallbacks(dimPanel)
        if (::panel.isInitialized && expanded) handler.postDelayed(dimPanel, 3000)
    }

    private fun adjustScale(delta: Int) {
        val next = (prefs.getInt("scale", 100) + delta).coerceIn(20, 300)
        prefs.edit().putInt("scale", next).apply()
    }

    private fun applySettings() {
        if (!::imageView.isInitialized) return
        val imageUri = prefs.getString("uri", null)
        if (imageUri.isNullOrBlank()) {
            imageView.setImageDrawable(null)
            imageView.visibility = View.GONE
            return
        }

        runCatching { imageView.setImageURI(Uri.parse(imageUri)) }
        val scale = prefs.getInt("scale", 100).coerceIn(20, 300) / 100f
        val alpha = prefs.getInt("alpha", 100).coerceIn(5, 100) / 100f
        val x = prefs.getInt("offset_x", 0).coerceIn(-1000, 1000)
        val y = prefs.getInt("offset_y", 0).coerceIn(-1000, 1000)

        imageView.scaleX = scale
        imageView.scaleY = scale
        imageView.alpha = alpha
        imageView.translationX = x.toFloat()
        imageView.translationY = y.toFloat()
        imageView.visibility = if (prefs.getBoolean("visible", false)) View.VISIBLE else View.GONE
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        if (::panel.isInitialized) runCatching { wm.removeView(panel) }
        if (::imageView.isInitialized) runCatching { wm.removeView(imageView) }
        super.onDestroy()
    }
}
