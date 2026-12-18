package com.example.overlaybutton

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.net.Uri
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView

class OverlayService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private lateinit var imageView: ImageView
    private val prefs by lazy { getSharedPreferences("cfg", Context.MODE_PRIVATE) }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applySettings() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        imageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        val params = LP(
            LP.MATCH_PARENT,
            LP.MATCH_PARENT,
            LP.TYPE_ACCESSIBILITY_OVERLAY,
            LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE or LP.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(imageView, params)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        applySettings()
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
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        if (::imageView.isInitialized) runCatching { windowManager.removeView(imageView) }
        super.onDestroy()
    }
}
