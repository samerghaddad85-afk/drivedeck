package com.drivedeck.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.drivedeck.data.DeckPrefs
import com.drivedeck.media.NowPlaying

/**
 * Reads facts about this screen with public Android APIs only, so the owner can send them
 * without ADB: Android version, screen size, permissions, speech engines, window settings,
 * and apps whose name or package looks related to climate, voice or the car.
 * It can also try to open any exported screen of such an app (for example the stock AC panel).
 */
class DiagnosticsActivity : Activity() {

    private val interesting = Regex("byd|climate|hvac|aircon|\\bair\\b|\\.ac\\b|vehicle|voice|speech|assist|split|multiwindow|car|auto", RegexOption.IGNORE_CASE)
    private val acLike = Regex("climate|hvac|aircon|\\bair\\b|\\.ac\\b|\\.ac\\.|aircond", RegexOption.IGNORE_CASE)
    private val climateComponent = Regex("climate|hvac|air.?con|vehicle|car.?property|car.?setting|byd.?auto.?ac", RegexOption.IGNORE_CASE)

    private lateinit var content: LinearLayout
    private val report = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { background = Ui.backdrop() }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 20), Ui.dp(context, 20), Ui.dp(context, 40))
        }
        val frame = FrameLayout(this)
        frame.addView(content, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, Ui.dp(this, 720)), ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_HORIZONTAL))
        scroll.addView(frame)
        setContentView(scroll)
        build()
    }

    private fun line(text: String, color: Int = Ui.TEXT, size: Float = 14f) {
        content.addView(Ui.label(this, text, size, color))
        report.append(text).append('\n')
    }

    private fun head(title: String) {
        content.addView(Ui.label(this, title, 18f, Ui.ACCENT).apply { setPadding(0, Ui.dp(context, 18), 0, Ui.dp(context, 6)) })
        report.append("\n== ").append(title).append(" ==\n")
    }

    private fun build() {
        content.addView(Ui.label(this, "تشخيص الشاشة", 24f))
        content.addView(Ui.button(this, "نسخ التقرير") { copyReport() })

        head("الجهاز")
        val dm = resources.displayMetrics
        line("الطراز: ${Build.MANUFACTURER} ${Build.MODEL} | أندرويد ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        line("الشاشة: ${dm.widthPixels}x${dm.heightPixels} كثافة ${dm.densityDpi}")
        line("المعمارية: ${Build.SUPPORTED_ABIS.joinToString()}")

        head("الأذونات والخدمات")
        line("العرض فوق التطبيقات: ${yes(Settings.canDrawOverlays(this))}")
        line("المايكروفون: ${yes(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)}")
        for (permission in listOf(
            "android.permission.BYDAUTO_AC_GET",
            "android.permission.BYDAUTO_AC_SET",
            "android.permission.BYDAUTO_AC_COMMON",
        )) {
            line("صلاحية السيارة $permission: ${yes(checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)}")
        }
        line("قراءة الأغنية الحالية: ${yes(NowPlaying(this).hasAccess())}")
        line("محرك التعرف على الكلام: ${yes(SpeechRecognizer.isRecognitionAvailable(this))}")
        val engines = packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo.packageName }
        line("خدمات التعرف: ${if (engines.isEmpty()) "لا يوجد" else engines.joinToString()}")

        head("جلسات الموسيقى")
        val sessions = NowPlaying(this).describeSessions()
        if (sessions.isEmpty()) line("لا توجد. شغّل أغنية ثم افتح هذه الشاشة.", Ui.MUTED)
        sessions.forEach { line(it, Ui.TEXT, 13f) }

        head("إعدادات النوافذ")
        for (k in listOf("enable_freeform_support", "force_resizable_activities", "enable_non_resizable_multi_window", "development_enable_freeform_windows_support")) {
            line("$k = ${Settings.Global.getString(contentResolver, k) ?: "غير معرّف"}")
        }
        line("نوافذ حرة في النظام: ${yes(packageManager.hasSystemFeature("android.software.freeform_window_management"))}")
        line("صورة داخل صورة: ${yes(packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))}")
        line("نوافذ متعددة: ${yes(packageManager.hasSystemFeature("android.software.activities_on_secondary_displays"))} (شاشات إضافية)")

        val pm = packageManager
        val all = try {
            pm.getInstalledPackages(
                PackageManager.GET_ACTIVITIES or
                    PackageManager.GET_SERVICES or
                    PackageManager.GET_PROVIDERS,
            )
        } catch (e: Exception) {
            pm.getInstalledPackages(0)
        }
        val matches = all.filter { p ->
            val label = pm.getApplicationLabel(p.applicationInfo).toString()
            interesting.containsMatchIn(p.packageName) || interesting.containsMatchIn(label)
        }.filter { it.packageName != packageName }.sortedBy { it.packageName }

        head("تطبيقات تشبه المكيف")
        val ac = matches.filter { acLike.containsMatchIn(it.packageName) || acLike.containsMatchIn(pm.getApplicationLabel(it.applicationInfo).toString()) }
        if (ac.isEmpty()) line("لا يوجد. انظر القائمة التالية.", Ui.MUTED)
        ac.forEach { appBlock(it, withButtons = true) }

        head("تطبيقات ذات صلة بالسيارة والصوت (${matches.size})")
        matches.filterNot { it in ac }.forEach { appBlock(it, withButtons = false) }

        head("خدمات النظام المحتملة للمكيّف")
        line("هذا فحص للواجهات المعلنة فقط؛ لا يرسل أوامر للمكيّف ولا يتجاوز صلاحيات BYD.", Ui.MUTED, 12f)
        val services = matches.flatMap { app ->
            app.services.orEmpty()
                .filter { climateComponent.containsMatchIn(it.name) }
                .map { service -> Triple(app, service, service.name) }
        }.distinctBy { "${it.first.packageName}/${it.third}" }.take(30)
        if (services.isEmpty()) {
            line("لم يُعثر على خدمة معلنة باسم واضح للمكيّف أو خصائص السيارة.", Ui.MUTED)
        } else {
            services.forEach { (app, service, name) ->
                val system = if (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0) "نظام" else "مستخدم"
                line(
                    "${app.packageName}/${name.removePrefix(app.packageName)} | " +
                        "مصدّرة: ${yes(service.exported)} | إذن الربط: ${service.permission ?: "لا يوجد"} | $system",
                    Ui.TEXT,
                    12f,
                )
            }
        }

        head("مزوّدو إعدادات السيارة المحتملون")
        val providers = matches.flatMap { app ->
            app.providers.orEmpty()
                .filter { climateComponent.containsMatchIn(it.name) || climateComponent.containsMatchIn(it.authority.orEmpty()) }
                .map { provider -> Triple(app, provider, provider.name) }
        }.distinctBy { "${it.first.packageName}/${it.third}" }.take(30)
        if (providers.isEmpty()) {
            line("لم يُعثر على مزوّد إعدادات معلن باسم واضح للمكيّف أو السيارة.", Ui.MUTED)
        } else {
            providers.forEach { (app, provider, name) ->
                line(
                    "${app.packageName}/${name.removePrefix(app.packageName)} | " +
                        "المعرّف: ${provider.authority} | مصدّر: ${yes(provider.exported)} | " +
                        "قراءة: ${provider.readPermission ?: "لا يوجد"} | كتابة: ${provider.writePermission ?: "لا يوجد"}",
                    Ui.TEXT,
                    12f,
                )
            }
        }

        head("ويدجت المكيّف أو السيارة")
        val widgets = AppWidgetManager.getInstance(this).installedProviders.filter { widget ->
            val label = widget.loadLabel(pm)?.toString().orEmpty()
            val providerName = "${widget.provider.packageName}/${widget.provider.className}"
            climateComponent.containsMatchIn(label) ||
                climateComponent.containsMatchIn(providerName) ||
                interesting.containsMatchIn(widget.provider.packageName)
        }
        if (widgets.isEmpty()) {
            line("لم تظهر ويدجت Android معلنة للمكيّف. قد تكون أزرار شريط BYD جزءاً داخلياً من واجهتها.", Ui.MUTED)
        } else {
            widgets.take(20).forEach { widget ->
                val label = widget.loadLabel(pm)?.toString().orEmpty().ifBlank { "بدون اسم" }
                line(
                    "$label | ${widget.provider.packageName}/${widget.provider.className} | " +
                        "${widget.minWidth}×${widget.minHeight} dp",
                    Ui.TEXT,
                    12f,
                )
            }
        }
    }

    private fun appBlock(p: PackageInfo, withButtons: Boolean) {
        val pm = packageManager
        val label = pm.getApplicationLabel(p.applicationInfo).toString()
        val system = if (p.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0) "نظام" else "مستخدم"
        line("$label | ${p.packageName} | ${p.versionName} | $system", Ui.TEXT, 13f)
        val exported = p.activities.orEmpty().filter { it.exported }
        if (exported.isNotEmpty()) {
            line("   أنشطة قابلة للفتح: ${exported.size}", Ui.MUTED, 12f)
            for (a in exported.take(if (withButtons) 12 else 3)) {
                line("   ${a.name.removePrefix(p.packageName)}", Ui.MUTED, 12f)
                if (withButtons) {
                    content.addView(Ui.button(this, "جرّب فتح ${a.name.substringAfterLast('.')}") { tryOpen(a.packageName, a.name) })
                    content.addView(Ui.button(this, "اعتمدها شاشة للمكيف") {
                        DeckPrefs(this).acScreen = ComponentName(a.packageName, a.name).flattenToString()
                        Toast.makeText(this, "زر المكيف سيفتح هذه الشاشة", Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }
    }

    private fun tryOpen(pkg: String, cls: String) {
        try {
            startActivity(Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Toast.makeText(this, "تم الفتح: ${cls.substringAfterLast('.')}", Toast.LENGTH_SHORT).show()
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "لا يوجد هذا النشاط", Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, "النظام يمنع فتحه من خارج التطبيق", Toast.LENGTH_LONG).show()
        }
    }

    private fun yes(b: Boolean) = if (b) "نعم" else "لا"

    private fun copyReport() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("DriveDeck", report.toString()))
        Toast.makeText(this, "نُسخ التقرير. الصقه في الدردشة", Toast.LENGTH_SHORT).show()
    }
}
