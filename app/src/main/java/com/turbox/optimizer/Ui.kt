package com.turbox.optimizer

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils

/** Bir temanın bütün renkleri. */
class Palette(
    val id: String, val title: Int, val light: Boolean,
    night: Long, panel: Long, line: Long, tick: Long,
    accent: Long, icon: Long, good: Long, chip: Long,
    amber: Long, coral: Long, text: Long, muted: Long
) {
    val night = night.toInt(); val panel = panel.toInt(); val line = line.toInt(); val tick = tick.toInt()
    val accent = accent.toInt(); val icon = icon.toInt(); val good = good.toInt(); val chip = chip.toInt()
    val amber = amber.toInt(); val coral = coral.toInt(); val text = text.toInt(); val muted = muted.toInt()
}

object Ui {
    val themes = listOf(
        Palette("gece", R.string.theme_night, false, 0xFF10122B, 0xFF1B1E40, 0xFF2B2F5C, 0xFF5A5F96, 0xFF5B51F0, 0xFFA39DFF, 0xFF1FE0B5, 0xFF173A4A, 0xFFFFB547, 0xFFFF6B5E, 0xFFF3F2FF, 0xFFB0B3D6),
        Palette("pist", R.string.theme_track, false, 0xFF1C1214, 0xFF2C1C1F, 0xFF46292E, 0xFF85595F, 0xFFD3263A, 0xFFFF8D98, 0xFFFFC83D, 0xFF4A3518, 0xFFFF9340, 0xFFFF5A5F, 0xFFFFF3F1, 0xFFD6B5B6),
        Palette("okyanus", R.string.theme_ocean, false, 0xFF06222E, 0xFF0D3343, 0xFF1A4A5E, 0xFF4C8196, 0xFF0A7A9E, 0xFF6FD3F2, 0xFF7CF0C4, 0xFF135048, 0xFFFFC55C, 0xFFFF7B6B, 0xFFEAF9FF, 0xFFA5C8D6),
        Palette("gunduz", R.string.theme_day, true, 0xFFEDEFFA, 0xFFFFFFFF, 0xFFD8DBEF, 0xFF9296BC, 0xFF5B51F0, 0xFF5B51F0, 0xFF007A62, 0xFFD6F3EA, 0xFFB86A00, 0xFFCF3428, 0xFF191B38, 0xFF585C80)
    )
    var theme = themes[0]
    var effects = true

    fun load(c: Context) {
        val p = prefs(c); val id = p.getString("theme", null)
        theme = if (id == CUSTOM) custom(p.getInt("hue", 280)) else themes.find { it.id == id } ?: themes[0]
        effects = p.getBoolean("effects", true)
    }

    /** Tek bir renk tonundan okunaklı bir koyu tema üretir. */
    fun custom(hue: Int): Palette {
        fun hsv(s: Float, v: Float, shift: Int = 0) = Color.HSVToColor(floatArrayOf(((hue + shift) % 360).toFloat(), s, v)).toLong()
        var v = .92f
        while (v > .3f && ColorUtils.calculateContrast(Color.WHITE, hsv(.75f, v).toInt()) < 4.5) v -= .02f
        return Palette(CUSTOM, R.string.theme_custom, false, hsv(.55f, .13f), hsv(.5f, .21f), hsv(.45f, .33f), hsv(.35f, .55f),
            hsv(.75f, v), hsv(.4f, 1f), hsv(.5f, .95f, 50), hsv(.5f, .3f, 50), 0xFFFFB547, 0xFFFF7468, hsv(.03f, 1f), hsv(.15f, .82f))
    }

    fun scoreColor(v: Float) = when { v < 40 -> CORAL; v < 65 -> AMBER; else -> GOOD }

    const val CUSTOM = "ozel"
    val NIGHT get() = theme.night
    val PANEL get() = theme.panel
    val LINE get() = theme.line
    val TICK get() = theme.tick
    val ACCENT get() = theme.accent
    val ICON get() = theme.icon
    val GOOD get() = theme.good
    val CHIP get() = theme.chip
    val AMBER get() = theme.amber
    val CORAL get() = theme.coral
    val TEXT get() = theme.text
    val MUTED get() = theme.muted
}
