package com.drivedeck.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.drivedeck.data.AppRepository
import com.drivedeck.data.BarItem
import com.drivedeck.data.DeckPrefs

class SettingsActivity : Activity() {

    private lateinit var prefs: DeckPrefs
    private lateinit var content: LinearLayout
    private var tickRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = DeckPrefs(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 16), Ui.dp(context, 20), Ui.dp(context, 32))
        }
        // Keep rows readable on wide head unit screens.
        val maxWidth = minOf(resources.displayMetrics.widthPixels, Ui.dp(this, 720))
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(content, FrameLayout.LayoutParams(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        }
        setContentView(scroll)
    }

    override fun onDestroy() {
        tickRunnable?.let { content.removeCallbacks(it) }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()

        section("الواجهة")
        content.addView(seek({ "عدد أعمدة التطبيقات: $it" }, 3, 8, prefs.columns) { prefs.columns = it })

        section("الشريط العلوي")
        val order = prefs.barOrder
        val enabled = prefs.barEnabled
        order.forEachIndexed { index, id ->
            val row = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
            val check = CheckBox(this).apply {
                text = BarItem.label(id)
                setTextColor(Ui.TEXT)
                isChecked = id in enabled
                isEnabled = id != BarItem.SETTINGS
                setOnCheckedChangeListener { _, on ->
                    prefs.barEnabled = if (on) prefs.barEnabled + id else prefs.barEnabled - id
                }
            }
            row.addView(check, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.button(this, "▲") { move(order, index, -1) })
            row.addView(Ui.button(this, "▼") { move(order, index, +1) })
            content.addView(row)
        }

        section("اللوحة العائمة والخريطة")
        content.addView(seek({ "عرض لوحة المكيف: $it٪" }, 20, 60, prefs.panelPercent) { prefs.panelPercent = it })
        content.addView(seek({ "عرض نافذة الخريطة: $it٪" }, 25, 80, prefs.mapPercent) { prefs.mapPercent = it })
        content.addView(Ui.button(this, "إلغاء شاشة المكيف المعتمدة") {
            prefs.acScreen = ""
            android.widget.Toast.makeText(this, "رجعت أزرار المكيف التجريبية", android.widget.Toast.LENGTH_SHORT).show()
        })

        val mapLabel = MapWindow.resolvePackage(this, prefs).ifBlank { "لم يُختر بعد" }
        content.addView(Ui.button(this, "تطبيق الخريطة: $mapLabel") { chooseMapApp() })

        content.addView(CheckBox(this).apply {
            text = "تشغيل اللوحة العائمة تلقائياً بعد إقلاع الشاشة"
            setTextColor(Ui.TEXT)
            isChecked = prefs.autoStartOverlay
            setOnCheckedChangeListener { _, on -> prefs.autoStartOverlay = on }
        })
        content.addView(CheckBox(this).apply {
            text = "فتح نافذة الخريطة تلقائياً عند تشغيل الشاشة الرئيسية"
            setTextColor(Ui.TEXT)
            isChecked = prefs.autoStartMap
            setOnCheckedChangeListener { _, on -> prefs.autoStartMap = on }
        })

        section("وضع الصوت")
        content.addView(Ui.button(this, "الوضع: ${com.drivedeck.voice.VoiceMode.label(prefs.voiceMode)}") {
            prefs.voiceMode = com.drivedeck.voice.VoiceMode.next(prefs.voiceMode)
            render()
        })
        content.addView(Ui.label(this,
            "دون إنترنت فقط: النموذج العربي على الجهاز، ولا يُرسل شيء. إنترنت فقط: محرك Google، بدون النموذج المحلي.",
            13f, Ui.MUTED))

        section("التعرف السحابي (اختياري)")
        content.addView(CheckBox(this).apply {
            text = "إذا لم أفهم الأمر، أرسل نصه (لا الصوت) إلى Google Gemini"
            setTextColor(Ui.TEXT)
            isChecked = prefs.cloudFallback
            setOnCheckedChangeListener { _, on -> prefs.cloudFallback = on }
        })
        val keySaved = prefs.cloudApiKey.isNotBlank()
        content.addView(Ui.button(this, if (keySaved) "مفتاح Gemini: محفوظ، اضغط للتغيير" else "مفتاح Gemini: غير محفوظ") {
            askCloudKey()
        })
        content.addView(Ui.label(this,
            "المفتاح يبقى على هذا الجهاز فقط. أنشئه من Google AI Studio. التعرف دون إنترنت يعمل بدونه.",
            13f, Ui.MUTED))

        section("الأذونات")
        val granted = Settings.canDrawOverlays(this)
        content.addView(Ui.label(this, if (granted) "إذن العرض فوق التطبيقات: مفعّل" else "إذن العرض فوق التطبيقات: غير مفعّل", 15f,
            if (granted) Ui.ACCENT else Ui.MUTED))
        if (!granted) {
            content.addView(Ui.button(this, "فتح شاشة الإذن") { openOverlayPermission() })
            content.addView(Ui.label(this, "إن لم تظهر الشاشة على السيارة: adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow", 12f, Ui.MUTED))
        }

        section("الصوت دون إنترنت")
        val status = Ui.label(this, "", 14f, Ui.MUTED)
        val action = Ui.button(this, "") {}
        content.addView(status)
        content.addView(action)
        content.addView(Ui.label(this, "يعمل عندما لا يتوفر الإنترنت أو محرك Google. يُنزَّل مرة واحدة (${com.drivedeck.voice.ModelDownloader.SIZE_MB} ميغابايت) ويحتاج مساحة حرة نحو 1.5 غيغابايت.", 12f, Ui.MUTED))
        tickRunnable?.let { content.removeCallbacks(it) }
        val tick = object : Runnable {
            fun set(tv: android.widget.TextView, text: String) { if (tv.text.toString() != text) tv.text = text }
            override fun run() {
                val d = com.drivedeck.voice.ModelDownloader
                val installed = d.isInstalled(this@SettingsActivity)
                when {
                    d.phase == com.drivedeck.voice.ModelDownloader.Phase.DOWNLOADING -> {
                        set(status, "جارٍ التنزيل: ${d.percent}٪ (اترك الشاشة متصلة بالإنترنت)")
                        set(action, "التنزيل جارٍ")
                        action.setOnClickListener {}
                    }
                    installed -> {
                        set(status, "النموذج العربي: مثبّت")
                        set(action, "حذف النموذج")
                        action.setOnClickListener { d.delete(this@SettingsActivity); run() }
                    }
                    else -> {
                        set(status, if (d.phase == com.drivedeck.voice.ModelDownloader.Phase.FAILED) "فشل التنزيل: ${d.error}" else "النموذج العربي: غير مثبّت")
                        set(action, "تنزيل النموذج (${d.SIZE_MB} ميغابايت)")
                        action.setOnClickListener { d.start(this@SettingsActivity); run() }
                    }
                }
                // Only keep polling while a download runs, so the screen stays still otherwise.
                if (d.phase == com.drivedeck.voice.ModelDownloader.Phase.DOWNLOADING) content.postDelayed(this, 1500)
            }
        }
        tickRunnable = tick
        content.post(tick)

        section("التشخيص")
        content.addView(Ui.button(this, "تشخيص الشاشة") { startActivity(Intent(this, DiagnosticsActivity::class.java)) })
        content.addView(Ui.label(this, "يعرض معلومات الشاشة وتطبيقات المكيف والصوت لتساعد في ربط المكيف الحقيقي.", 12f, Ui.MUTED))

        section("التطبيقات المثبّتة")
        content.addView(Ui.button(this, "مسح الشريط السفلي") {
            prefs.dock = emptyList()
            Toast.makeText(this, "تم المسح", Toast.LENGTH_SHORT).show()
        })
        content.addView(Ui.label(this, "اضغط مطولاً على أي تطبيق في الشاشة الرئيسية لتثبيته في الشريط السفلي.", 12f, Ui.MUTED))
    }

    private fun section(title: String) {
        content.addView(Ui.label(this, title, 18f, Ui.ACCENT).apply {
            setPadding(0, Ui.dp(context, 20), 0, Ui.dp(context, 6))
        })
    }

    private fun move(order: List<String>, index: Int, delta: Int) {
        val target = index + delta
        if (target !in order.indices) return
        val mutable = order.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        prefs.barOrder = mutable
        render()
    }

    /** A labelled slider. The label text updates while dragging; the value saves on every change. */
    private fun seek(label: (Int) -> String, min: Int, max: Int, current: Int, onChange: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val text: TextView = Ui.label(this, label(current), 15f)
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = current - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, progress: Int, fromUser: Boolean) {
                    val v = progress + min
                    text.text = label(v)
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(text)
        box.addView(bar)
        return box
    }

    private fun chooseMapApp() {
        val apps = AppRepository.load(packageManager, packageName)
        if (apps.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("اختر تطبيق الخريطة")
            .setItems(apps.map { it.label }.toTypedArray()) { _, which ->
                prefs.mapPackage = apps[which].packageName
                render()
            }
            .show()
    }

    private fun askCloudKey() {
        val input = android.widget.EditText(this).apply {
            hint = "AIza… (من Google AI Studio)"
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.cloudApiKey)
        }
        AlertDialog.Builder(this)
            .setTitle("مفتاح Gemini")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                prefs.cloudApiKey = input.text.toString()
                render()
            }
            .setNeutralButton("حذف المفتاح") { _, _ ->
                prefs.cloudApiKey = ""
                render()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun openOverlayPermission() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "الشاشة غير متاحة هنا. استخدم أمر adb المكتوب أدناه.", Toast.LENGTH_LONG).show()
        }
    }
}
