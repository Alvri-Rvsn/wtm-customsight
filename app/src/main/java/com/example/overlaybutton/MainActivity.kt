package com.example.overlaybutton

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private lateinit var preview: ImageView
    private lateinit var status: TextView

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("uri", uri.toString()).apply()
                preview.setImageURI(uri)
                Toast.makeText(this, "PNG berhasil dipilih", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal membuka gambar: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "WTM Custom Sight"
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "CUSTOM IMAGE OVERLAY"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Pilih PNG transparan dan aktifkan overlay. Trigger SIGHT: tap untuk tampil/sembunyi, geser untuk pindah. Trigger ZOOM: swipe atas/bawah untuk zoom, tap untuk zoom sedikit, tahan 0,45 detik lalu geser untuk memindahkan. Keduanya memudar setelah 3 detik."
            textSize = 14f
            setPadding(0, 8, 0, 16)
        })

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            setBackgroundColor(0x22333333)
            setPadding(12, 12, 12, 12)
        }
        root.addView(preview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (180 * resources.displayMetrics.density).toInt()
        ))

        root.addView(actionButton("Pilih gambar PNG") { pickImage.launch(arrayOf("image/png", "image/*")) })
        root.addView(actionButton("Buka pengaturan Aksesibilitas") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        status = TextView(this).apply { textSize = 13f; setPadding(0, 10, 0, 10) }
        root.addView(status)

        addSlider(root, "Ukuran", "scale", 20, 300, 100, "%")
        addSlider(root, "Transparansi", "alpha", 5, 100, 100, "%")
        addSlider(root, "Geser horizontal", "offset_x", -1000, 1000, 0, "")
        addSlider(root, "Geser vertikal", "offset_y", -1000, 1000, 0, "")

        root.addView(actionButton("Tampilkan / sembunyikan overlay") {
            val show = !prefs.getBoolean("visible", false)
            prefs.edit().putBoolean("visible", show).apply()
            updateStatus()
            Toast.makeText(this, if (show) "Overlay diaktifkan" else "Overlay disembunyikan", Toast.LENGTH_SHORT).show()
        })
        root.addView(actionButton("Reset pengaturan") {
            prefs.edit().putInt("scale", 100).putInt("alpha", 100)
                .putInt("offset_x", 0).putInt("offset_y", 0)
                .remove("sight_x").remove("sight_y").remove("zoom_x").remove("zoom_y").apply()
            recreate()
        })
        root.addView(TextView(this).apply {
            text = "Catatan: aktifkan layanan WTM Custom Sight di Aksesibilitas agar overlay dapat muncul di atas aplikasi lain. Matikan kembali jika sudah selesai."
            textSize = 12f
            setPadding(0, 16, 0, 8)
        })

        prefs.getString("uri", null)?.let { runCatching { preview.setImageURI(Uri.parse(it)) } }
        updateStatus()
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun addSlider(parent: LinearLayout, label: String, key: String, min: Int, max: Int, default: Int, suffix: String) {
        val value = prefs.getInt(key, default).coerceIn(min, max)
        val title = TextView(this).apply { textSize = 14f }
        parent.addView(title)
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = value - min
        }
        fun update(v: Int) {
            title.text = "$label: $v$suffix"
            prefs.edit().putInt(key, v).apply()
        }
        update(value)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                update(progress + min)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        parent.addView(bar)
    }

    private fun updateStatus() {
        val hasImage = !prefs.getString("uri", null).isNullOrBlank()
        val visible = prefs.getBoolean("visible", false)
        status.text = "Gambar: ${if (hasImage) "dipilih" else "belum dipilih"}  •  Overlay: ${if (visible) "aktif" else "tersembunyi"}"
    }
}
