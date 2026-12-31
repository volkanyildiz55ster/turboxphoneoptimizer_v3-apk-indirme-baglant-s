package com.turbox.optimizer

import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.concurrent.TimeUnit

object Notify {
    const val GUARD = "turbox_guard"; const val ALERTS = "turbox_alerts"; const val REMINDERS = "turbox_reminders"

    fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    fun build(c: Context, channel: String, title: String, body: String): Notification {
        val (name, importance) = when (channel) {
            GUARD -> R.string.channel_guard to NotificationManager.IMPORTANCE_LOW
            ALERTS -> R.string.channel_alerts to NotificationManager.IMPORTANCE_HIGH
            else -> R.string.channel_reminders to NotificationManager.IMPORTANCE_DEFAULT
        }
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel, c.getString(name), importance))
        return NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_gauge).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(openApp(c)).setAutoCancel(channel != GUARD)
            .setOngoing(channel == GUARD).setOnlyAlertOnce(channel == GUARD)
            .setPriority(if (channel == ALERTS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT).build()
    }

    fun post(c: Context, id: Int, n: Notification) { if (allowed(c)) c.getSystemService(NotificationManager::class.java).notify(id, n) }
}

/** Isınma ve %80 şarj uyarıları için açık kalan servis. İki uyarı da kapalıysa çalışmaz. */
class GuardService : Service() {
    private var hotSent = false
    private var fullSent = false
    private var shown = ""
    private val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = check(i) }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 300, Notify.build(this, Notify.GUARD, getString(R.string.guard_title), getString(R.string.guard_starting)), type)
        registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { check(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!wanted(this)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    private fun check(i: Intent) {
        val r = Device.read(this, i); val p = prefs(this)
        History.get(this).add(r)
        val line = getString(R.string.guard_line, r.temp, r.level)
        if (line != shown) { shown = line; Notify.post(this, 300, Notify.build(this, Notify.GUARD, getString(R.string.guard_title), line)) }
        if (r.temp < Device.HOT - 3) hotSent = false
        if (r.temp >= Device.HOT && !hotSent && p.getBoolean(HEAT, false)) {
            hotSent = true; Notify.post(this, 302, Notify.build(this, Notify.ALERTS, getString(R.string.alert_hot_title), getString(R.string.alert_hot_body, r.temp)))
        }
        if (!r.charging) fullSent = false
        if (r.charging && r.level >= 80 && !fullSent && p.getBoolean(CHARGE, false)) {
            fullSent = true; Notify.post(this, 303, Notify.build(this, Notify.ALERTS, getString(R.string.alert_charge_title, r.level), getString(R.string.alert_charge_body)))
        }
    }

    override fun onDestroy() { unregisterReceiver(receiver); super.onDestroy() }

    companion object {
        const val HEAT = "watch_heat"; const val CHARGE = "watch_charge"
        fun wanted(c: Context) = prefs(c).run { getBoolean(HEAT, false) || getBoolean(CHARGE, false) }
        fun sync(c: Context) {
            val i = Intent(c, GuardService::class.java)
            try { if (wanted(c)) ContextCompat.startForegroundService(c, i) else c.stopService(i) } catch (_: IllegalStateException) { }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) GuardService.sync(c) }
}

/** Haftalık bakım bildirimi. */
class MaintenanceWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val c = Lang.wrap(applicationContext)
        Notify.post(c, 301, Notify.build(c, Notify.REMINDERS, c.getString(R.string.reminder_notice_title), c.getString(R.string.reminder_notice_body)))
        return Result.success()
    }
}

/** Yarım saatte bir geçmişe kayıt ekler ve widget'ı yeniler. */
class SampleWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        History.get(applicationContext).add(Device.read(applicationContext))
        StatusWidget.refresh(applicationContext)
        return Result.success()
    }
}

object Schedule {
    fun all(c: Context) {
        val w = WorkManager.getInstance(c)
        w.enqueueUniquePeriodicWork("turbox_weekly_maintenance", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<MaintenanceWorker>(7, TimeUnit.DAYS).setInitialDelay(7, TimeUnit.DAYS).build())
        w.enqueueUniquePeriodicWork("turbox_sample", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SampleWorker>(30, TimeUnit.MINUTES).build())
    }
}

class StatusWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = draw(c, m, ids)

    companion object {
        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = m.getAppWidgetIds(ComponentName(c, StatusWidget::class.java))
            if (ids.isNotEmpty()) draw(c, m, ids)
        }

        private fun draw(base: Context, m: AppWidgetManager, ids: IntArray) {
            m.updateAppWidget(ids, views(base))
        }

        fun views(base: Context): RemoteViews {
            val c = Lang.wrap(base); Ui.load(base)
            val r = Device.read(base)
            return RemoteViews(base.packageName, R.layout.widget_status).apply {
                setInt(R.id.widget_bg, "setColorFilter", Ui.PANEL)
                setImageViewBitmap(R.id.widget_arc, arc(r.score))
                setTextViewText(R.id.widget_score, "${r.score}"); setTextColor(R.id.widget_score, Ui.TEXT)
                setTextViewText(R.id.widget_battery, c.getString(R.string.widget_battery, r.level)); setTextColor(R.id.widget_battery, Ui.TEXT)
                setTextViewText(R.id.widget_temp, c.getString(R.string.degrees, r.temp)); setTextColor(R.id.widget_temp, if (r.temp >= Device.HOT) Ui.CORAL else Ui.MUTED)
                setOnClickPendingIntent(R.id.widget_root, Notify.openApp(base))
            }
        }

        private fun arc(score: Int): Bitmap {
            val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val c = Canvas(b); val box = RectF(16f, 16f, 176f, 176f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 20f; strokeCap = Paint.Cap.ROUND; color = Ui.LINE }
            c.drawArc(box, 150f, 240f, false, p)
            p.color = Ui.scoreColor(score.toFloat()); c.drawArc(box, 150f, 240f * score / 100, false, p)
            return b
        }
    }
}

/** Bildirim panelindeki düğme: dokununca ölçer ve puanı üzerinde gösterir. */
class QuickTile : TileService() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))
    override fun onStartListening() { val t = qsTile ?: return; t.state = Tile.STATE_INACTIVE; t.updateTile() }
    override fun onClick() {
        val r = Device.read(this); History.get(this).add(r); StatusWidget.refresh(applicationContext)
        val t = qsTile ?: return
        val text = getString(R.string.tile_score, r.score, r.temp)
        t.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = text else t.label = text
        t.updateTile()
    }
}
