package id.edgetouch.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var enableButton: Button
    private lateinit var batteryStatusText: TextView
    private lateinit var batteryButton: Button
    private lateinit var radioLeft: RadioButton
    private lateinit var radioRight: RadioButton
    private lateinit var ySeek: SeekBar
    private lateinit var yValueText: TextView
    private lateinit var opacitySeek: SeekBar
    private lateinit var opacityValueText: TextView

    private var updatingUi = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RustBridge.ensureInit(this)
        setContentView(buildUi())
        syncControlsFromRust()
    }

    override fun onResume() {
        super.onResume()
        refreshServiceStatus()
    }

    override fun onPause() {
        RustBridge.nativeSaveConfig()
        super.onPause()
    }

    private fun buildUi(): ScrollView {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(
                    dp(20) + bars.left,
                    dp(24) + bars.top,
                    dp(20) + bars.right,
                    dp(28) + bars.bottom
                )
                insets
            }
        }

        val title = TextView(this).apply {
            text = "EdgeTouch"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "Garis tipis di tepi layar untuk kunci layar, screenshot, volume, dan menu daya."
            textSize = 14f
            alpha = 0.72f
            setPadding(0, dp(4), 0, dp(20))
        }
        root.addView(title)
        root.addView(subtitle)

        // Status Card
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0x14808080)
                setStroke(dp(1), 0x26808080)
            }
        }
        statusText = TextView(this).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        enableButton = Button(this).apply {
            text = "Buka Pengaturan Aksesibilitas"
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        statusCard.addView(statusText)
        statusCard.addView(
            enableButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )
        root.addView(statusCard)

        // Battery Optimization Card (prevents OS / Unisoc from killing AccessibilityService)
        val batteryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0x14808080)
                setStroke(dp(1), 0x26808080)
            }
        }
        batteryStatusText = TextView(this).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        batteryButton = Button(this).apply {
            text = "Bebaskan dari Hemat Baterai"
            isAllCaps = false
            setOnClickListener {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                runCatching { startActivity(intent) }.onFailure {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }
        batteryCard.addView(batteryStatusText)
        batteryCard.addView(
            batteryButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
        root.addView(
            batteryCard,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        // Section: Side
        root.addView(sectionLabel("Sisi Layar"))
        val sideGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        radioLeft = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Kiri"
            setPadding(0, 0, dp(24), 0)
        }
        radioRight = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Kanan"
        }
        sideGroup.addView(radioLeft)
        sideGroup.addView(radioRight)
        sideGroup.setOnCheckedChangeListener { _, checkedId ->
            if (!updatingUi) {
                val side = if (checkedId == radioLeft.id) 0 else 1
                pushConfigUpdate(side = side)
            }
        }
        root.addView(sideGroup)

        // Section: Y%
        val yHeader = rowHeader("Posisi Atas - Bawah")
        yValueText = yHeader.second
        root.addView(yHeader.first)
        ySeek = SeekBar(this).apply {
            max = 90 // represents 5..95
            setOnSeekBarChangeListener(simpleSeekListener { progress ->
                val pct = progress + 5
                yValueText.text = "$pct%"
                if (!updatingUi) pushConfigUpdate(yPercent = pct)
            })
        }
        root.addView(ySeek)

        // Section: Opacity%
        val opHeader = rowHeader("Kejelasan Garis")
        opacityValueText = opHeader.second
        root.addView(opHeader.first)
        opacitySeek = SeekBar(this).apply {
            max = 85 // represents 15..100
            setOnSeekBarChangeListener(simpleSeekListener { progress ->
                val pct = progress + 15
                opacityValueText.text = "$pct%"
                if (!updatingUi) pushConfigUpdate(opacityPercent = pct)
            })
        }
        root.addView(opacitySeek)

        return ScrollView(this).apply { addView(root) }
    }

    private fun sectionLabel(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(22), 0, dp(8))
    }

    private fun rowHeader(label: String): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, dp(6))
        }
        val title = TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        val value = TextView(this).apply {
            textSize = 14f
            alpha = 0.78f
            gravity = Gravity.END
        }
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return row to value
    }

    private fun simpleSeekListener(onChanged: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            onChanged(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {
            RustBridge.nativeSaveConfig()
        }
    }

    private fun syncControlsFromRust() {
        updatingUi = true
        val cfg = RustBridge.getConfig()
        if (cfg.side == 0) radioLeft.isChecked = true else radioRight.isChecked = true
        ySeek.progress = (cfg.yPercent - 5).coerceIn(0, 90)
        yValueText.text = "${cfg.yPercent}%"
        opacitySeek.progress = (cfg.opacityPercent - 15).coerceIn(0, 85)
        opacityValueText.text = "${cfg.opacityPercent}%"
        updatingUi = false
    }

    private fun pushConfigUpdate(
        side: Int = if (radioLeft.isChecked) 0 else 1,
        yPercent: Int = ySeek.progress + 5,
        opacityPercent: Int = opacitySeek.progress + 15
    ) {
        RustBridge.nativeSetConfig(side, yPercent, opacityPercent)
        EdgeTouchService.instance?.onConfigUpdated()
    }

    private fun refreshServiceStatus() {
        val active = EdgeTouchService.instance != null || isAccessibilityEnabledInSettings()
        if (active) {
            statusText.text = "Status: Aktif, garis tepi siap digunakan"
            statusText.setTextColor(0xFF16A34A.toInt())
        } else {
            statusText.text = "Status: Belum aktif, nyalakan EdgeTouch di Aksesibilitas"
            statusText.setTextColor(0xFFDC2626.toInt())
        }

        val pm = getSystemService(PowerManager::class.java)
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(packageName)
        if (ignoringBattery) {
            batteryStatusText.text = "Baterai: Tidak dibatasi (aman dari kill sistem)"
            batteryStatusText.setTextColor(0xFF16A34A.toInt())
            batteryButton.visibility = View.GONE
        } else {
            batteryStatusText.text = "Baterai: Masih dibatasi (bisa bikin aksesibilitas mati sendiri)"
            batteryStatusText.setTextColor(0xFFD97706.toInt())
            batteryButton.visibility = View.VISIBLE
        }
    }

    private fun isAccessibilityEnabledInSettings(): Boolean {
        val expected = ComponentName(this, EdgeTouchService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }
}
