package com.turbox.optimizer

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.StatFs
import java.util.Locale
import kotlin.math.abs

fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("turbox", Context.MODE_PRIVATE)

/** Uygulama içinden seçilen dili uygular; seçim yoksa telefonun dili kullanılır. */
object Lang {
    fun wrap(c: Context): Context {
        val tag = prefs(c).getString("lang", null) ?: return c
        val config = Configuration(c.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return c.createConfigurationContext(config)
    }
}

class Reading(
    val freeRam: Long, val totalRam: Long, val freeDisk: Long, val totalDisk: Long,
    val level: Int, val temp: Float, val charging: Boolean, val health: Int, val millivolts: Int
) {
    val ramShare = freeRam.toDouble() / totalRam.coerceAtLeast(1)
    val diskShare = freeDisk.toDouble() / totalDisk.coerceAtLeast(1)
    val score = (50 + (ramShare * 25).toInt() + (diskShare * 25).toInt()).coerceIn(1, 100)
}

object Device {
    const val HOT = 45f

    fun read(c: Context, battery: Intent? = null): Reading {
        val b = battery ?: c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val mem = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val disk = StatFs(c.filesDir.absolutePath)
        return Reading(
            mem.availMem, mem.totalMem, disk.availableBytes, disk.totalBytes,
            (b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0) * 100 / (b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1),
            (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
            (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            b?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1,
            b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        )
    }

    /** Yaklaşık şarj gücü. Bazı telefonlar akımı µA yerine mA verir; küçük değerler mA sayılır. */
    fun watts(c: Context, millivolts: Int): Double? {
        val raw = c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Int.MIN_VALUE || raw == 0 || millivolts <= 0) return null
        val size = abs(raw.toDouble())
        val amps = if (size < 10_000) size / 1000 else size / 1_000_000
        return amps * millivolts / 1000
    }
}
