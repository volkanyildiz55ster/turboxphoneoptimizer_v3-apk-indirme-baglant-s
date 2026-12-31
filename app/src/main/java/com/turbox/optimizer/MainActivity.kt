package com.turbox.optimizer

import android.Manifest
import android.animation.AnimatorInflater
import android.animation.ValueAnimator
import android.app.*
import android.app.usage.StorageStatsManager
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewAnimationUtils
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.documentfile.provider.DocumentFile
import com.turbox.optimizer.R.string as S
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

class MainActivity : AppCompatActivity() {
    private lateinit var root: LinearLayout
    private lateinit var frame: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var speedLines: SpeedLinesView
    private lateinit var gauge: GaugeView
    private val prefs by lazy { getSharedPreferences("turbox", MODE_PRIVATE) }
    private lateinit var warning: TextView
    private lateinit var lastRun: TextView
    private lateinit var ram: Stat
    private lateinit var storage: Stat
    private lateinit var battery: Stat
    private lateinit var batteryTag: TextView
    private lateinit var heatTag: TextView
    private lateinit var networkTag: TextView
    private var sheet: BottomSheetDialog? = null
    private lateinit var now: Reading
    private val locale get() = resources.configuration.locales[0]

    private class Stat(val value: TextView, val bar: ProgressBar)

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) readBattery(intent)
        }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        Ui.load(this)
        now = Device.read(this)
        buildUi()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { readBattery(it) }
        Schedule.all(this); GuardService.sync(this); requestNotificationPermission()
        analyze()
        if (Ui.effects && savedInstanceState == null) cascade()
    }

    /** Açılışta bölümler sırayla yerine oturur. */
    private fun cascade() {
        for (i in 0 until root.childCount) root.getChildAt(i).apply {
            alpha = 0f; translationY = dp(36).toFloat()
            animate().alpha(1f).translationY(0f).setStartDelay(i.coerceAtMost(9) * 55L).setDuration(420).setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    /** Yeni tema, dokunulan noktadan dairesel olarak yayılır. */
    private fun changeTheme(theme: Palette, from: View?) {
        if (theme === Ui.theme) return
        prefs.edit().putString("theme", theme.id).apply()
        val old = frame; val offset = scroll.scrollY
        val at = IntArray(2).also { from?.getLocationInWindow(it) }
        val x = if (from == null) old.width / 2 else at[0] + from.width / 2
        val y = if (from == null) old.height else at[1] + from.height / 2
        val snapshot = if (Ui.effects && old.width > 0) Bitmap.createBitmap(old.width, old.height, Bitmap.Config.ARGB_8888).also { old.draw(Canvas(it)) } else null
        Ui.theme = theme
        buildUi()
        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { readBattery(it) }
        networkTag.text = networkType()
        analyze()
        StatusWidget.refresh(applicationContext)
        val fresh = frame; val host = fresh.parent as View
        if (snapshot != null) host.background = BitmapDrawable(resources, snapshot)
        fresh.doOnLayout {
            scroll.scrollTo(0, offset)
            if (snapshot != null) ViewAnimationUtils.createCircularReveal(fresh, x, y, 0f, hypot(fresh.width.toFloat(), fresh.height.toFloat())).apply {
                duration = 550
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { host.background = null } })
                start()
            }
        }
    }

    override fun onResume() { super.onResume(); networkTag.text = networkType() }

    private fun readBattery(intent: Intent) {
        now = Device.read(this, intent)
        batteryTag.text = percent(now.level)
        heatTag.text = getString(S.degrees, now.temp)
        val hot = now.temp >= Device.HOT
        heatTag.setTextColor(if (hot) Ui.CORAL else Ui.GOOD)
        warning.visibility = if (hot) View.VISIBLE else View.GONE
        warning.text = getString(S.hot_banner, now.temp)
        battery.value.text = percent(now.level)
        battery.bar.progress = now.level
    }

    // ---- Arayüz ----

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun wide(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun buildUi() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(28)) }
        scroll = ScrollView(this).apply { addView(root); isVerticalScrollBarEnabled = false }
        speedLines = SpeedLinesView(this)
        frame = FrameLayout(this).apply { setBackgroundColor(Ui.NIGHT); addView(speedLines); addView(scroll) }
        window.setBackgroundDrawable(ColorDrawable(Ui.NIGHT))
        @Suppress("DEPRECATION") run { window.navigationBarColor = Ui.NIGHT }
        WindowCompat.getInsetsController(window, frame).apply { isAppearanceLightStatusBars = Ui.theme.light; isAppearanceLightNavigationBars = Ui.theme.light }
        ViewCompat.setOnApplyWindowInsetsListener(frame) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        setContentView(frame)

        lateinit var look: View
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(text("TurboX", 26f, Ui.TEXT, true)); names.addView(text(getString(S.maker), 13f, Ui.MUTED))
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_palette); imageTintList = ColorStateList.valueOf(Ui.ICON); contentDescription = getString(S.pick_theme)
            background = RippleDrawable(ColorStateList.valueOf(Ui.ACCENT and 0x55FFFFFF), shape(Ui.PANEL, 24), null)
            setOnClickListener { scroll.smoothScrollTo(0, look.top - dp(60)) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header)
        warning = text("", 14f, Ui.NIGHT, true).apply { background = shape(Ui.CORAL, 12); setPadding(dp(14), dp(12), dp(14), dp(12)); visibility = View.GONE }
        root.addView(warning, wide(12))

        gauge = GaugeView(this)
        root.addView(gauge, wide(12))

        val stats = LinearLayout(this)
        ram = addStat(stats, getString(S.free_ram)); storage = addStat(stats, getString(S.free_disk)); battery = addStat(stats, getString(S.battery))
        root.addView(stats, wide(8))

        root.addView(Button(this).apply {
            text = getString(S.analyze); isAllCaps = false; textSize = 17f; setTextColor(-1); minHeight = dp(56)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(Ui.ACCENT, 28), null)
            stateListAnimator = AnimatorInflater.loadStateListAnimator(this@MainActivity, R.animator.press)
            setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); analyze() }
        }, wide(22))
        lastRun = text("", 13f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        root.addView(lastRun, wide(10))

        val measure = group(S.group_measure)
        addRow(measure, R.drawable.ic_cpu, S.cpu, S.cpu_sub, getString(S.cores, Runtime.getRuntime().availableProcessors())) { cpuGpuInfo() }
        batteryTag = addRow(measure, R.drawable.ic_battery, S.battery_health, S.battery_sub, "") { batteryInfo() }
        heatTag = addRow(measure, R.drawable.ic_chart, S.history, S.history_sub, "") { history(1) }
        networkTag = addRow(measure, R.drawable.ic_wifi, S.net, S.net_sub, "") { networkTest() }
        addRow(measure, R.drawable.ic_spark, S.ai, S.ai_sub, getString(S.ai_tag)) { if (SecretStore.has(this)) assistant() else assistantSetup() }

        val tools = group(S.group_clean)
        addRow(tools, R.drawable.ic_files, S.files, S.files_sub, getString(S.files_tag)) { chooseFolder() }
        addRow(tools, R.drawable.ic_apps, S.apps, S.apps_sub, getString(S.apps_tag)) { appSizes() }
        addRow(tools, R.drawable.ic_game, S.game, S.game_sub, getString(S.setting)) { gamingMode() }

        val follow = group(S.group_follow)
        addWatch(follow, R.drawable.ic_heat, S.watch_heat, S.watch_heat_sub, GuardService.HEAT)
        addWatch(follow, R.drawable.ic_plug, S.watch_charge, S.watch_charge_sub, GuardService.CHARGE)
        addRow(follow, R.drawable.ic_widget, S.widget, S.widget_sub, getString(S.add)) { addWidget() }
        addRow(follow, R.drawable.ic_tile, S.tile, S.tile_sub, getString(S.add)) { addTile() }
        addRow(follow, R.drawable.ic_report, S.report, S.report_sub, getString(S.report_tag)) { dailyReport() }
        addRow(follow, R.drawable.ic_cloud, S.drive, S.drive_sub, "Google") { if (prefs.getBoolean("drive_on", false)) connectDrive() else driveIntro() }
        addRow(follow, R.drawable.ic_bell, S.reminder, S.reminder_sub, getString(S.reminder_tag)) { show(R.drawable.ic_bell, S.reminder, getString(S.reminder_body)) }

        val appearance = group(S.group_look); look = appearance
        appearance.addView(themePicker())
        lateinit var effectTag: TextView
        effectTag = addRow(appearance, R.drawable.ic_spark, S.effects, S.effects_sub, onOff(Ui.effects)) {
            Ui.effects = !Ui.effects; prefs.edit().putBoolean("effects", Ui.effects).apply()
            effectTag.text = onOff(Ui.effects)
            if (Ui.effects) speedLines.run()
        }
        addRow(appearance, R.drawable.ic_globe, S.language, S.language_sub, getString(S.language_name)) { chooseLanguage() }

        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        val about = group(S.group_about)
        addRow(about, R.drawable.ic_person, "Volkan Yıldız", getString(S.maker_sub), getString(S.version, version)) { show(R.drawable.ic_person, "TurboX $version", getString(S.about_body)) }
        addRow(about, R.drawable.ic_lock, S.privacy, S.privacy_sub, getString(S.privacy_tag)) { show(R.drawable.ic_lock, S.privacy, getString(S.privacy_body)) }
        root.addView(text(getString(S.footer), 12f, Ui.MUTED), wide(24))
    }

    private fun onOff(on: Boolean) = getString(if (on) S.on else S.off)
    private fun percent(n: Int) = getString(S.percent, n)

    private fun themePicker() = LinearLayout(this).apply {
        setPadding(dp(6), dp(16), dp(6), dp(14))
        for (t in Ui.themes + Ui.custom(prefs.getInt("hue", 280))) {
            val on = t.id == Ui.theme.id; val name = getString(t.title)
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(t.night, t.night, t.accent, t.good); setStroke(dp(if (on) 3 else 1), if (on) Ui.GOOD else Ui.TICK)
            }
            val col = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isFocusable = true; isSelected = on
                contentDescription = getString(S.theme_desc, name)
                stateListAnimator = AnimatorInflater.loadStateListAnimator(this@MainActivity, R.animator.press)
                setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (t.id == Ui.CUSTOM) customColor() else if (!on) changeTheme(t, it) }
            }
            col.addView(View(this@MainActivity).apply { background = dot }, LinearLayout.LayoutParams(dp(46), dp(46)))
            col.addView(text(name, 12f, if (on) Ui.TEXT else Ui.MUTED, on).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(6), 0, 0) })
            addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun customColor() {
        var hue = prefs.getInt("hue", 280)
        val dot = View(this).apply { background = shape(Ui.custom(hue).accent, 14) }
        val bar = SeekBar(this).apply {
            max = 359; progress = hue; splitTrack = false; contentDescription = getString(S.custom_title)
            progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, IntArray(13) { android.graphics.Color.HSVToColor(floatArrayOf(it * 30f % 360, .75f, .9f)) }).apply { cornerRadius = dp(8).toFloat() }
            thumbTintList = ColorStateList.valueOf(Ui.TEXT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, v: Int, user: Boolean) { hue = v; dot.background = shape(Ui.custom(v).accent, 14) }
                override fun onStartTrackingTouch(b: SeekBar) = Unit
                override fun onStopTrackingTouch(b: SeekBar) = Unit
            })
        }
        val box = column().apply { addView(dot, LinearLayout.LayoutParams(-1, dp(56))); addView(bar, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(16) }) }
        show(R.drawable.ic_palette, S.custom_title, getString(S.custom_body), S.custom_apply, box, cancel = true) {
            prefs.edit().putInt("hue", hue).apply(); changeTheme(Ui.custom(hue), null)
        }
    }

    private fun chooseLanguage() {
        val box = column()
        for ((tag, name) in listOf("tr" to "Türkçe", "en" to "English")) box.addView(choice(name) {
            sheet?.dismiss(); prefs.edit().putString("lang", tag).apply(); StatusWidget.refresh(applicationContext); recreate()
        }, wide(8))
        show(R.drawable.ic_globe, S.language, getString(S.language_body), extra = box)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun choice(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 15f; setTextColor(Ui.TEXT); minHeight = dp(48); stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(Ui.ACCENT and 0x55FFFFFF), shape(Ui.LINE, 14), null)
        setOnClickListener { action() }
    }

    private fun addWatch(panel: LinearLayout, icon: Int, title: Int, subtitle: Int, key: String) {
        lateinit var tag: TextView
        tag = addRow(panel, icon, title, subtitle, onOff(prefs.getBoolean(key, false))) {
            val on = !prefs.getBoolean(key, false)
            prefs.edit().putBoolean(key, on).apply(); tag.text = onOff(on); GuardService.sync(this)
            if (on) { requestNotificationPermission(); show(icon, title, getString(S.watch_on) + if (Notify.allowed(this)) "" else getString(S.watch_blocked)) }
        }
    }

    private fun addWidget() {
        val m = getSystemService(AppWidgetManager::class.java)
        if (m == null || !m.isRequestPinAppWidgetSupported || !m.requestPinAppWidget(ComponentName(this, StatusWidget::class.java), null, null)) show(R.drawable.ic_widget, S.widget, getString(S.widget_manual))
    }

    private fun addTile() {
        if (Build.VERSION.SDK_INT >= 33) getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(this, QuickTile::class.java), getString(S.tile_label), android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_gauge), mainExecutor) { }
        else show(R.drawable.ic_tile, S.tile, getString(S.tile_manual))
    }

    private fun addStat(parent: LinearLayout, name: String): Stat {
        val value = text(getString(S.none), 20f, Ui.TEXT).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progressTintList = ColorStateList.valueOf(Ui.GOOD); progressBackgroundTintList = ColorStateList.valueOf(Ui.TICK)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), 0) }
        col.addView(value); col.addView(bar, LinearLayout.LayoutParams(-1, dp(12))); col.addView(text(name, 13f, Ui.MUTED))
        parent.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        return Stat(value, bar)
    }

    private fun group(title: Int): LinearLayout {
        root.addView(text(getString(title), 18f, Ui.TEXT, true).apply { ViewCompat.setAccessibilityHeading(this, true) }, wide(28))
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = shape(Ui.PANEL, 20); clipToOutline = true }
        root.addView(panel, wide(10))
        return panel
    }

    private fun addRow(panel: LinearLayout, icon: Int, title: Int, subtitle: Int, tag: String, action: () -> Unit) = addRow(panel, icon, getString(title), getString(subtitle), tag, action)
    private fun addRow(panel: LinearLayout, icon: Int, title: String, subtitle: String, tag: String, action: () -> Unit): TextView {
        if (panel.childCount > 0) panel.addView(View(this).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(58) })
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(68); setPadding(dp(18), dp(10), dp(14), dp(10))
            background = RippleDrawable(ColorStateList.valueOf(Ui.ACCENT and 0x55FFFFFF), null, shape(-1, 0))
            stateListAnimator = AnimatorInflater.loadStateListAnimator(this@MainActivity, R.animator.press)
            isFocusable = true
            setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); action() }
        }
        row.addView(ImageView(this).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(Ui.ICON) }, LinearLayout.LayoutParams(dp(24), dp(24)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(10), 0) }
        col.addView(text(title, 16f, Ui.TEXT, true)); col.addView(text(subtitle, 13f, Ui.MUTED))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val chip = text(tag, 12f, Ui.GOOD, true).apply { background = shape(Ui.CHIP, 10); setPadding(dp(9), dp(4), dp(9), dp(4)); maxLines = 1 }
        row.addView(chip)
        panel.addView(row, LinearLayout.LayoutParams(-1, -2))
        return chip
    }

    private fun show(icon: Int, title: Int, body: String, button: Int = S.close, extra: View? = null, cancel: Boolean = false, onButton: () -> Unit = {}) = show(icon, getString(title), body, button, extra, cancel, onButton)

    /** Sonucu alttan açılan panelde gösterir; panel zaten açıksa içeriğini yeniler. */
    private fun show(icon: Int, title: String, body: String, button: Int = S.close, extra: View? = null, cancel: Boolean = false, onButton: () -> Unit = {}): TextView? {
        if (isFinishing || isDestroyed) return null
        val box = column().apply {
            setPadding(dp(24), dp(24), dp(24), dp(20))
            background = GradientDrawable().apply { setColor(Ui.PANEL); val r = dp(28).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(Ui.GOOD) }, LinearLayout.LayoutParams(dp(28), dp(28)))
        head.addView(text(title, 20f, Ui.TEXT, true).apply { setPadding(dp(12), 0, 0, 0) })
        box.addView(head)
        val message = text(body, 15f, Ui.TEXT).apply { setLineSpacing(0f, 1.25f) }
        box.addView(message, wide(16))
        if (extra != null) box.addView(extra, wide(16))
        val dialog = sheet?.takeIf { it.isShowing } ?: BottomSheetDialog(this).also { sheet = it }
        dialog.setOnDismissListener(null)
        box.addView(Button(this).apply {
            text = getString(button); isAllCaps = false; textSize = 16f; setTextColor(-1); minHeight = dp(52)
            background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(Ui.ACCENT, 26), null); stateListAnimator = null
            setOnClickListener { dialog.dismiss(); onButton() }
        }, wide(22))
        if (cancel) box.addView(Button(this).apply {
            text = getString(S.cancel); isAllCaps = false; textSize = 15f; setTextColor(Ui.MUTED); minHeight = dp(48); stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(Ui.ACCENT and 0x55FFFFFF), null, shape(-1, 24)); setOnClickListener { dialog.dismiss() }
        }, wide(6))
        dialog.setContentView(androidx.core.widget.NestedScrollView(this).apply { addView(box) })
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.setBackgroundColor(0)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        @Suppress("DEPRECATION") dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (!dialog.isShowing) dialog.show()
        return message
    }

    // ---- Özellikler ----

    private fun size(bytes: Long) = if (bytes >= 1L shl 30) getString(S.size_gb, bytes / 1073741824.0) else if (bytes >= 1L shl 20) getString(S.size_mb, bytes / 1048576.0) else getString(S.size_kb, bytes / 1024.0)
    private fun fillBar(bar: ProgressBar, target: Int) = ValueAnimator.ofInt(0, target).apply { duration = 1200; addUpdateListener { bar.progress = it.animatedValue as Int }; start() }

    private fun analyze() {
        if (Ui.effects) gauge.post { speedLines.centerY = gauge.top + gauge.height * .6f - scroll.scrollY; speedLines.run() }
        now = Device.read(this)
        gauge.run(now.score)
        ram.value.text = size(now.freeRam); storage.value.text = size(now.freeDisk)
        fillBar(ram.bar, (now.ramShare * 100).toInt()); fillBar(storage.bar, (now.diskShare * 100).toInt()); fillBar(battery.bar, now.level)
        lastRun.text = getString(S.last_run, SimpleDateFormat("HH:mm", locale).format(Date()))
        val reading = now; val app = applicationContext
        Thread { History.get(app).add(reading); StatusWidget.refresh(app) }.start()
    }

    private fun cpuGpuInfo() {
        val gl = getSystemService(ActivityManager::class.java).deviceConfigurationInfo.glEsVersion ?: getString(S.health_unknown)
        show(R.drawable.ic_cpu, S.cpu, getString(S.cpu_body, Runtime.getRuntime().availableProcessors(), Build.SUPPORTED_ABIS.joinToString(), gl))
    }

    private fun batteryInfo() {
        now = Device.read(this)
        val health = getString(when (now.health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> S.health_good; BatteryManager.BATTERY_HEALTH_OVERHEAT -> S.health_hot
            BatteryManager.BATTERY_HEALTH_DEAD -> S.health_dead; BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> S.health_volt
            BatteryManager.BATTERY_HEALTH_COLD -> S.health_cold; else -> S.health_unknown
        })
        var charge = getString(S.charge_no)
        if (now.charging) {
            charge = Device.watts(this, now.millivolts)?.let { getString(S.charge_watts, it) } ?: getString(S.charge_unknown)
            val left = if (Build.VERSION.SDK_INT >= 28) getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() else -1L
            if (left > 0) charge += getString(S.charge_left, (left / 60000).toInt().coerceAtLeast(1))
        }
        show(R.drawable.ic_battery, S.battery_health, getString(S.battery_body, percent(now.level), health, getString(S.degrees, now.temp), charge))
    }

    private fun history(days: Int) {
        val to = System.currentTimeMillis(); val from = to - days * History.DAY
        val points = History.get(this).since(from)
        val box = column()
        box.addView(LinearLayout(this).apply {
            for ((n, label) in listOf(1 to S.day, 7 to S.week)) addView(choice(getString(label)) { history(n) }.apply {
                isSelected = n == days
                if (n == days) { setTextColor(-1); background = shape(Ui.ACCENT, 14) }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = if (n == 1) 0 else dp(8) })
        })
        var body = getString(S.history_empty)
        if (points.size >= 2) {
            val peak = points.maxBy { it.temp }
            body = getString(S.history_peak, getString(S.degrees, peak.temp), SimpleDateFormat("d MMM HH:mm", locale).format(Date(peak.time)))
            box.addView(text(getString(S.chart_battery), 14f, Ui.TEXT, true), wide(18))
            box.addView(ChartView(this, points, from, to, 0f, 100f, Ui.GOOD, null, { it.level.toFloat() }) { percent(it.toInt()) }, wide(4))
            val low = (kotlin.math.floor(points.minOf { it.temp } / 10) * 10).coerceAtMost(20f)
            val high = (kotlin.math.ceil(peak.temp / 10) * 10).coerceAtLeast(50f)
            box.addView(text(getString(S.chart_temp), 14f, Ui.TEXT, true), wide(14))
            box.addView(ChartView(this, points, from, to, low, high, Ui.ICON, Device.HOT, { it.temp }) { getString(S.degrees, it) }, wide(4))
            box.addView(choice(getString(S.history_clear)) { History.get(this).clear(); history(days) }, wide(14))
        }
        show(R.drawable.ic_chart, S.history, body, extra = box)
    }

    // ---- Gemini yardımcısı ----

    private val chat = mutableListOf<Turn>()

    private fun input(hint: Int) = EditText(this).apply {
        setHint(hint); setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); textSize = 15f; background = shape(Ui.LINE, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    private fun assistantSetup(error: String? = null) {
        val field = input(S.ai_key_hint).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
        val box = column().apply {
            addView(choice(getString(S.ai_get_key)) { openLink("https://aistudio.google.com/apikey") }); addView(field, wide(10))
        }
        show(R.drawable.ic_spark, S.ai, (if (error == null) "" else error + "\n\n") + getString(S.ai_intro), S.ai_save, box, cancel = true) {
            val key = field.text.toString().trim()
            if (key.isEmpty()) assistantSetup(getString(S.ai_key_empty)) else {
                show(R.drawable.ic_spark, S.ai, getString(S.ai_checking))
                background({ val model = Gemini(key).pickModel(); SecretStore.save(this, key); prefs.edit().putString("ai_model", model).apply() }) { failure ->
                    if (failure == null) assistant() else assistantSetup(problem(failure))
                }
            }
        }
    }

    private fun assistant() {
        val box = column(); val log = column(); box.addView(log)
        fun bubble(t: Turn) = log.addView(text(t.text, 15f, if (t.fromUser) -1 else Ui.TEXT).apply {
            background = shape(if (t.fromUser) Ui.ACCENT else Ui.LINE, 14); setPadding(dp(14), dp(10), dp(14), dp(10)); setLineSpacing(0f, 1.2f); setTextIsSelectable(!t.fromUser)
        }, wide(8).apply { if (t.fromUser) marginStart = dp(40) else marginEnd = dp(24) })
        chat.forEach { bubble(it) }
        val field = input(S.ai_ask_hint).apply { maxLines = 4; filters = arrayOf(android.text.InputFilter.LengthFilter(1000)) }
        val hints = column()
        val status = text("", 13f, Ui.MUTED)
        val send = Button(this)
        fun ask(question: String) {
            if (question.isBlank() || !send.isEnabled) return
            val key = SecretStore.load(this) ?: return assistantSetup(getString(S.ai_key_lost))
            send.isEnabled = false; send.alpha = .5f; hints.visibility = View.GONE; field.setText("")
            val turn = Turn(true, question.trim()); bubble(turn); status.text = getString(S.ai_thinking)
            val turns = chat.takeLast(8) + turn; val language = if (locale.language == "tr") "Turkish" else "English"
            var answer: String? = null
            background({
                val g = Gemini(key); val system = Gemini.system(Gemini.facts(this, Device.read(this)), language)
                answer = try { g.ask(prefs.getString("ai_model", null) ?: g.pickModel(), system, turns) } catch (e: HttpError) {
                    if (e.code != 404) throw e
                    // Model kaldırılmışsa güncel olanı seçip bir kez daha dener
                    val model = g.pickModel(); prefs.edit().putString("ai_model", model).apply(); g.ask(model, system, turns)
                }
            }) { failure ->
                send.isEnabled = true; send.alpha = 1f
                val reply = answer
                if (failure != null) { status.text = problem(failure); field.setText(question) }
                else if (reply == null) { status.text = getString(S.ai_blocked); field.setText(question) }
                else { status.text = getString(S.ai_caution); val t = Turn(false, reply); chat.add(turn); chat.add(t); bubble(t) }
            }
        }
        if (chat.isEmpty()) for (q in listOf(S.ai_q1, S.ai_q2, S.ai_q3)) hints.addView(choice(getString(q)) { ask(getString(q)) }, wide(8))
        box.addView(hints); box.addView(status, wide(10)); box.addView(field, wide(10))
        send.apply {
            text = getString(S.ai_send); isAllCaps = false; textSize = 16f; setTextColor(-1); minHeight = dp(50); stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(Ui.ACCENT, 25), null); setOnClickListener { ask(field.text.toString()) }
        }
        box.addView(send, wide(10))
        val support = getString(S.support_email)
        if (support.isNotEmpty() && chat.isNotEmpty()) box.addView(choice(getString(S.ai_report)) {
            val mail = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$support")).putExtra(Intent.EXTRA_SUBJECT, "TurboX AI").putExtra(Intent.EXTRA_TEXT, chat.last().text)
            try { startActivity(mail) } catch (_: ActivityNotFoundException) { }
        }, wide(10))
        box.addView(choice(getString(S.ai_forget)) { SecretStore.clear(this); chat.clear(); sheet?.dismiss(); Toast.makeText(this, S.ai_forgotten, Toast.LENGTH_SHORT).show() }, wide(10))
        show(R.drawable.ic_spark, S.ai, getString(S.ai_ready), extra = box)
    }

    private fun openLink(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (_: ActivityNotFoundException) { } }

    /** İşi arka planda yapar, sonucu ekrana bildirir. Ekran kapandıysa bildirmez. */
    private fun background(work: () -> Unit, done: (Exception?) -> Unit) {
        Thread {
            val failure = try { work(); null } catch (e: Exception) { e }
            runOnUiThread { if (!isFinishing && !isDestroyed) done(failure) }
        }.start()
    }

    private fun problem(e: Exception): String = when {
        e is HttpError && e.code == 429 -> getString(S.error_quota)
        e is HttpError -> getString(S.error_google, e.code, e.message)
        e is java.io.IOException -> getString(S.error_network)
        else -> getString(S.error_other)
    }

    // ---- Google Drive yedeği ----

    private val googleConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try { driveReady(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data)) } catch (e: ApiException) { driveFailed(e) }
    }

    private fun driveIntro() = show(R.drawable.ic_cloud, S.drive, getString(S.drive_intro), S.drive_sign_in, cancel = true) { connectDrive() }

    private fun connectDrive(attempt: Int = 1) {
        show(R.drawable.ic_cloud, S.drive, getString(S.drive_connecting))
        Identity.getAuthorizationClient(this).authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DriveBackup.SCOPE))).build())
            .addOnSuccessListener(this) { r ->
                val consent = r.pendingIntent
                if (r.hasResolution() && consent != null) googleConsent.launch(IntentSenderRequest.Builder(consent.intentSender).build()) else driveReady(r)
            }
            .addOnFailureListener(this) { e ->
                // 7 (ağ) ve 8 (iç hata) geçici olabilir; kısa aralıkla iki kez daha dener
                if ((e as? ApiException)?.statusCode in listOf(7, 8) && attempt < 3) frame.postDelayed({ if (!isFinishing && !isDestroyed && sheet?.isShowing == true) connectDrive(attempt + 1) }, attempt * 1500L)
                else driveFailed(e)
            }
    }

    internal fun driveFailed(e: Exception) {
        val code = (e as? ApiException)?.statusCode ?: -1
        when (code) {
            16, 12501 -> show(R.drawable.ic_cloud, S.drive, getString(S.drive_cancelled))
            7 -> show(R.drawable.ic_cloud, S.drive, getString(S.error_network), S.retry, cancel = true) { connectDrive() }
            else -> {
                val sha = signingSha1(); val box = column()
                box.addView(choice(getString(S.drive_copy_package)) { copy(packageName) })
                box.addView(choice(getString(S.drive_copy_sha)) { copy(sha) }, wide(8))
                box.addView(choice(getString(S.drive_open_console)) { openLink("https://console.cloud.google.com/auth/clients") }, wide(8))
                show(R.drawable.ic_cloud, S.drive, getString(S.drive_failed, packageName, sha, code, e.message ?: "-"), S.retry, box, cancel = true) { connectDrive() }
            }
        }
    }

    private fun copy(value: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("TurboX", value))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, S.copied, Toast.LENGTH_SHORT).show()
    }

    /** Yüklü uygulamanın gerçek imza parmak izi; Google Cloud'daki değerle aynı olmalıdır. */
    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("PackageManagerGetSignatures")
    private fun signingSha1(): String {
        val signatures = if (Build.VERSION.SDK_INT >= 28) packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
            else packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
        val first = signatures?.firstOrNull() ?: return "-"
        return java.security.MessageDigest.getInstance("SHA-1").digest(first.toByteArray()).joinToString(":") { "%02X".format(it) }
    }

    private fun driveReady(result: AuthorizationResult) {
        val token = result.accessToken
        if (token == null) { driveFailed(IllegalStateException()); return }
        prefs.edit().putBoolean("drive_on", true).apply()
        driveHome(DriveBackup(token), token)
    }

    internal fun driveHome(drive: DriveBackup, token: String, note: String = "") {
        show(R.drawable.ic_cloud, S.drive, getString(S.drive_connecting))
        var email = ""; var info: DriveBackup.Info? = null
        background({ email = drive.email(); info = drive.find() }) { failure ->
            if (failure != null) { driveProblem(failure, token); return@background }
            val found = info
            val time = found?.let { try { SimpleDateFormat("d MMM yyyy HH:mm", locale).format(Date.from(java.time.Instant.parse(it.modified))) } catch (_: Exception) { it.modified } } ?: getString(S.drive_none)
            fun step(message: Int, work: () -> Unit) { show(R.drawable.ic_cloud, S.drive, getString(S.drive_working)); background(work) { if (it == null) driveHome(drive, token, getString(message) + "\n\n") else driveProblem(it, token) } }
            val box = column()
            box.addView(choice(getString(S.drive_backup)) { step(S.drive_backed) { drive.upload(Backup.create(this)) } })
            if (found != null) {
                box.addView(choice(getString(S.drive_restore)) { confirmDrive(S.drive_restore_ask, S.drive_restore) { restoreDrive(drive, found.id, token) } }, wide(8))
                box.addView(choice(getString(S.drive_delete)) { confirmDrive(S.drive_delete_ask, S.drive_delete) { step(S.drive_deleted) { drive.delete(found.id) } } }, wide(8))
            }
            box.addView(choice(getString(S.drive_disconnect)) {
                show(R.drawable.ic_cloud, S.drive, getString(S.drive_working))
                background({ drive.revoke() }) {
                    if (it != null) driveProblem(it, token) else { prefs.edit().remove("drive_on").apply(); forget(token); show(R.drawable.ic_cloud, S.drive, getString(S.drive_disconnected)) }
                }
            }, wide(8))
            show(R.drawable.ic_cloud, S.drive, note + getString(S.drive_status, email, time), extra = box)
        }
    }

    private fun confirmDrive(question: Int, yes: Int, action: () -> Unit) = show(R.drawable.ic_cloud, S.drive, getString(question), yes, cancel = true) { action() }

    private fun restoreDrive(drive: DriveBackup, id: String, token: String) {
        show(R.drawable.ic_cloud, S.drive, getString(S.drive_working))
        background({ val content = drive.download(id); try { Backup.restore(applicationContext, content) } catch (e: Exception) { throw IllegalArgumentException(e) } }) {
            if (it != null) { driveProblem(it, token); return@background }
            Toast.makeText(this, S.drive_restored, Toast.LENGTH_LONG).show()
            sheet?.dismiss(); GuardService.sync(this); StatusWidget.refresh(applicationContext); recreate()
        }
    }

    private fun driveProblem(e: Exception, token: String) {
        if (e is HttpError && e.code == 401) forget(token)
        show(R.drawable.ic_cloud, S.drive, if (e is IllegalArgumentException) getString(S.drive_bad_file) else problem(e))
    }

    private fun forget(token: String) { Identity.getAuthorizationClient(this).clearToken(ClearTokenRequest.builder().setToken(token).build()) }

    private fun gamingMode() {
        show(R.drawable.ic_game, S.game, getString(S.game_body), S.open_settings, cancel = true) {
            try { startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun networkType(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        return when {
            caps == null -> getString(S.net_off)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> getString(S.net_mobile)
            else -> getString(S.net_other)
        }
    }

    private fun networkTest() {
        val type = networkType(); networkTag.text = type
        if (type == getString(S.net_off)) { show(R.drawable.ic_wifi, S.net, getString(S.net_offline)); return }
        show(R.drawable.ic_wifi, S.net, getString(S.net_ask, type), S.net_start, cancel = true) { runSpeedTest() }
    }

    private fun runSpeedTest(test: SpeedTest = SpeedTest()) {
        val wait = getString(S.net_wait); val fail = getString(S.net_fail)
        var dns = wait; var down = wait; var up = getString(S.none)
        val message = show(R.drawable.ic_wifi, S.net, getString(S.net_result, dns, down, up), S.net_stop) ?: return
        sheet?.setOnDismissListener { test.cancelled.set(true) }
        fun refresh() { val line = getString(S.net_result, dns, down, up); runOnUiThread { message.text = line } }
        Thread {
            val start = android.os.SystemClock.elapsedRealtime()
            dns = try { InetAddress.getByName("speed.cloudflare.com"); getString(S.net_ms, (android.os.SystemClock.elapsedRealtime() - start).toInt()) } catch (_: Exception) { fail }
            refresh()
            down = test.download { down = getString(S.net_mbps, it); refresh() }?.let { getString(S.net_mbps, it) } ?: fail
            up = wait; refresh()
            up = test.upload { up = getString(S.net_mbps, it); refresh() }?.let { getString(S.net_mbps, it) } ?: fail
            val line = getString(S.net_result, dns, down, up)
            runOnUiThread { if (!test.cancelled.get()) show(R.drawable.ic_wifi, S.net, line) }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun chooseFolder() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try { startActivityForResult(pick, 41) } catch (_: ActivityNotFoundException) { show(R.drawable.ic_files, S.files, getString(S.files_none)) }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 41 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        show(R.drawable.ic_files, S.files, getString(S.files_wait))
        Thread {
            val result = try { DocumentFile.fromTreeUri(this, uri)?.let { FileScanner(contentResolver).scan(it) } } catch (_: Exception) { null }
            runOnUiThread { if (result == null) show(R.drawable.ic_files, S.files, getString(S.files_fail)) else showFiles(result) }
        }.start()
    }

    internal fun showFiles(result: ScanResult) {
        val summary = getString(S.files_summary, result.scanned, result.large.size, result.copies.size)
        val items = (result.large + result.copies).sortedByDescending { it.size }
        if (items.isEmpty()) { show(R.drawable.ic_files, S.files, summary); return }
        val box = column(); val checks = mutableListOf<Pair<CheckBox, Found>>()
        for (f in items.take(60)) {
            val check = CheckBox(this).apply {
                text = if (f.keeper == null) getString(S.files_large, f.name, size(f.size)) else getString(S.files_copy, f.name, size(f.size), f.keeper.name ?: "?")
                textSize = 14f; setTextColor(Ui.TEXT); buttonTintList = ColorStateList.valueOf(Ui.GOOD); minHeight = dp(52); setPadding(dp(8), dp(6), 0, dp(6))
            }
            checks.add(check to f); box.addView(check, wide())
        }
        if (items.size > 60) box.addView(text(getString(S.files_more), 13f, Ui.MUTED), wide(8))
        show(R.drawable.ic_files, S.files, summary + "\n\n" + getString(S.files_hint), S.files_delete, box, cancel = true) {
            val picked = checks.filter { it.first.isChecked }.map { it.second }
            if (picked.isEmpty()) { Toast.makeText(this, S.files_pick_one, Toast.LENGTH_SHORT).show(); showFiles(result) } else confirmDelete(picked)
        }
    }

    private fun confirmDelete(picked: List<Found>) {
        val names = picked.take(10).joinToString("\n") { it.name } + if (picked.size > 10) "\n…" else ""
        show(R.drawable.ic_files, S.files, getString(S.files_confirm, picked.size, size(picked.sumOf { it.size }), names), S.files_confirm_yes, cancel = true) {
            show(R.drawable.ic_files, S.files, getString(S.files_deleting))
            Thread {
                val gone = FileScanner(contentResolver).delete(picked)
                val line = getString(S.files_done, gone.size, size(gone.sumOf { it.size })) + if (gone.size < picked.size) getString(S.files_skipped, picked.size - gone.size) else ""
                runOnUiThread { show(R.drawable.ic_files, S.files, line); if (!isDestroyed) analyze() }
            }.start()
        }
    }

    private class AppSize(val pkg: String, val name: String, val icon: android.graphics.drawable.Drawable, val bytes: Long)

    private fun usageAllowed(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java); val uid = Process.myUid()
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, packageName) else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun appSizes() {
        if (!usageAllowed()) {
            show(R.drawable.ic_apps, S.apps, getString(S.apps_ask), S.open_settings, cancel = true) {
                try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
            return
        }
        show(R.drawable.ic_apps, S.apps, getString(S.apps_wait))
        val closed = AtomicBoolean(false); sheet?.setOnDismissListener { closed.set(true) }
        Thread {
            val stats = getSystemService(StorageStatsManager::class.java)
            val launchers = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val list = launchers.map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.mapNotNull { a ->
                try {
                    val s = stats.queryStatsForPackage(a.storageUuid, a.packageName, Process.myUserHandle())
                    a to s.appBytes + s.dataBytes
                } catch (_: Exception) { null }
            }.sortedByDescending { it.second }.take(25).map { (a, bytes) -> AppSize(a.packageName, a.loadLabel(packageManager).toString(), a.loadIcon(packageManager), bytes) }
            runOnUiThread { if (!closed.get()) showApps(list) }
        }.start()
    }

    private fun showApps(list: List<AppSize>) {
        if (list.isEmpty()) { show(R.drawable.ic_apps, S.apps, getString(S.apps_none)); return }
        val box = column()
        for (a in list) box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56); isFocusable = true
            background = RippleDrawable(ColorStateList.valueOf(Ui.ACCENT and 0x55FFFFFF), null, shape(-1, 12))
            addView(ImageView(this@MainActivity).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(dp(36), dp(36)))
            addView(text(a.name, 15f, Ui.TEXT).apply { setPadding(dp(14), 0, dp(10), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(text(size(a.bytes), 14f, Ui.GOOD, true))
            setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", a.pkg, null))) }
        }, wide())
        show(R.drawable.ic_apps, S.apps, getString(S.apps_hint), extra = box)
    }

    private fun dailyReport() {
        now = Device.read(this)
        val body = getString(S.report_body, SimpleDateFormat("dd.MM.yyyy HH:mm", locale).format(Date()), now.score, size(now.freeRam), size(now.freeDisk), percent(now.level), getString(S.degrees, now.temp))
        show(R.drawable.ic_report, S.report, body, S.report_share, cancel = true) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "TurboX\n$body"), getString(S.report_share)))
        }
    }

    private fun requestNotificationPermission() { if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9) }
    override fun onDestroy() { sheet?.dismiss(); unregisterReceiver(batteryReceiver); super.onDestroy() }
}
