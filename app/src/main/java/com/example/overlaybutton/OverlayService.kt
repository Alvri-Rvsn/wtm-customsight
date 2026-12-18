package com.example.overlaybutton

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Visual-only controls:
 * - Sight trigger: tap to show/hide the PNG; drag to reposition.
 * - Zoom trigger: swipe up/down to change visual scale; long-press then drag to reposition.
 * No touch forwarding or synthetic gestures are performed.
 */
class OverlayService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private lateinit var imageView: ImageView
    private lateinit var sightTrigger: TextView
    private lateinit var zoomTrigger: TextView
    private lateinit var sightParams: LP
    private lateinit var zoomParams: LP

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("cfg", Context.MODE_PRIVATE) }

    private var sightDragging = false
    private var zoomDragging = false
    private var sightDownX = 0f
    private var sightDownY = 0f
    private var zoomDownX = 0f
    private var zoomDownY = 0f
    private var sightStartX = 0
    private var sightStartY = 0
    private var zoomStartX = 0
    private var zoomStartY = 0
    private var lastZoomY = 0f
    private var zoomMoved = false

    private val sightDim = Runnable {
        if (::sightTrigger.isInitialized && !sightDragging) sightTrigger.alpha = 0.38f
    }
    private val zoomDim = Runnable {
        if (::zoomTrigger.isInitialized && !zoomDragging) zoomTrigger.alpha = 0.38f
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

        buildTriggers()
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        applySettings()
        scheduleDim()
    }

    private fun buildTriggers() {
        sightTrigger = makeTrigger("SIGHT").apply {
            setOnTouchListener { _, event -> handleSightTouch(event) }
        }
        zoomTrigger = makeTrigger("ZOOM").apply {
            setOnTouchListener { _, event -> handleZoomTouch(event) }
        }

        val defaultSightX = dp(16)
        val defaultSightY = dp(220)
        val defaultZoomX = dp(16)
        val defaultZoomY = dp(290)

        sightParams = triggerParams(
            prefs.getInt("sight_x", defaultSightX),
            prefs.getInt("sight_y", defaultSightY)
        )
        zoomParams = triggerParams(
            prefs.getInt("zoom_x", defaultZoomX),
            prefs.getInt("zoom_y", defaultZoomY)
        )

        wm.addView(sightTrigger, sightParams)
        wm.addView(zoomTrigger, zoomParams)
    }

    private fun makeTrigger(label: String) = TextView(this).apply {
        text = label
        textSize = 10f
        setTextColor(0xFFFFFFFF.toInt())
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(10), dp(10), dp(10))
        setBackgroundColor(0xAA20242B.toInt())
        alpha = 1f
        elevation = dp(8).toFloat()
        contentDescription = "$label visual overlay trigger"
    }

    private fun triggerParams(x: Int, y: Int) = LP(
        LP.WRAP_CONTENT, LP.WRAP_CONTENT, LP.TYPE_ACCESSIBILITY_OVERLAY,
        LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x.coerceAtLeast(0)
        this.y = y.coerceAtLeast(0)
    }

    private fun handleSightTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sightDragging = false
                sightDownX = event.rawX
                sightDownY = event.rawY
                sightStartX = sightParams.x
                sightStartY = sightParams.y
                handler.removeCallbacks(sightDim)
                sightTrigger.alpha = 1f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - sightDownX
                val dy = event.rawY - sightDownY
                if (!sightDragging && (abs(dx) > dp(7) || abs(dy) > dp(7))) sightDragging = true
                if (sightDragging) {
                    sightParams.x = (sightStartX + dx).roundToInt().coerceAtLeast(0)
                    sightParams.y = (sightStartY + dy).roundToInt().coerceAtLeast(0)
                    updateTrigger(sightTrigger, sightParams)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (sightDragging) {
                    dockTrigger(sightParams, sightTrigger, "sight")
                } else {
                    val visible = !prefs.getBoolean("visible", false)
                    prefs.edit().putBoolean("visible", visible).apply()
                }
                sightDragging = false
                scheduleDim()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                sightDragging = false
                scheduleDim()
                return true
            }
        }
        return true
    }

    private fun handleZoomTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                zoomDragging = false
                zoomMoved = false
                zoomDownX = event.rawX
                zoomDownY = event.rawY
                zoomStartX = zoomParams.x
                zoomStartY = zoomParams.y
                lastZoomY = event.rawY
                handler.removeCallbacks(zoomDim)
                zoomTrigger.alpha = 1f
                handler.postDelayed({
                    if (::zoomTrigger.isInitialized && !zoomMoved) {
                        zoomDragging = true
                        zoomTrigger.text = "MOVE"
                    }
                }, 450)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val totalDx = event.rawX - zoomDownX
                val totalDy = event.rawY - zoomDownY
                if (abs(totalDx) > dp(7) || abs(totalDy) > dp(7)) zoomMoved = true

                if (zoomDragging) {
                    zoomParams.x = (zoomStartX + totalDx).roundToInt().coerceAtLeast(0)
                    zoomParams.y = (zoomStartY + totalDy).roundToInt().coerceAtLeast(0)
                    updateTrigger(zoomTrigger, zoomParams)
                } else if (zoomMoved) {
                    // Swipe up zooms in; swipe down zooms out.
                    val delta = lastZoomY - event.rawY
                    if (abs(delta) >= dp(1)) {
                        val change = (delta / dp(2)).roundToInt()
                        if (change != 0) adjustScale(change)
                        lastZoomY = event.rawY
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacksAndMessages(null)
                if (zoomDragging) {
                    dockTrigger(zoomParams, zoomTrigger, "zoom")
                } else if (!zoomMoved) {
                    adjustScale(5)
                }
                zoomDragging = false
                zoomTrigger.text = "ZOOM"
                scheduleDim()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacksAndMessages(null)
                zoomDragging = false
                zoomTrigger.text = "ZOOM"
                scheduleDim()
                return true
            }
        }
        return true
    }

    private fun updateTrigger(view: View, params: LP) {
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun dockTrigger(params: LP, view: View, key: String) {
        val screenWidth = resources.displayMetrics.widthPixels
        val viewWidth = view.width.coerceAtLeast(dp(48))
        params.x = if (params.x + viewWidth / 2 < screenWidth / 2) 0
                   else (screenWidth - viewWidth).coerceAtLeast(0)
        prefs.edit()
            .putInt("${key}_x", params.x)
            .putInt("${key}_y", params.y)
            .apply()
        updateTrigger(view, params)
    }

    private fun scheduleDim() {
        handler.removeCallbacks(sightDim)
        handler.removeCallbacks(zoomDim)
        if (::sightTrigger.isInitialized) handler.postDelayed(sightDim, 3000)
        if (::zoomTrigger.isInitialized) handler.postDelayed(zoomDim, 3000)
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

        imageView.animate().cancel()
        imageView.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
        imageView.alpha = alpha
        imageView.translationX = x.toFloat()
        imageView.translationY = y.toFloat()
        imageView.visibility = if (prefs.getBoolean("visible", false)) View.VISIBLE else View.GONE
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        if (::sightTrigger.isInitialized) runCatching { wm.removeView(sightTrigger) }
        if (::zoomTrigger.isInitialized) runCatching { wm.removeView(zoomTrigger) }
        if (::imageView.isInitialized) runCatching { wm.removeView(imageView) }
        super.onDestroy()
    }
}
