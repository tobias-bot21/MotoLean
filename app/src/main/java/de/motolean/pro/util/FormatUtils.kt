package de.motolean.pro.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val dateFmt = SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.GERMAN)

    fun formatDeg(value: Float, showDecimals: Boolean = false): String {
        return if (showDecimals) {
            String.format(Locale.GERMAN, "%.1f°", value)
        } else {
            String.format(Locale.GERMAN, "%.0f°", value)
        }
    }

    fun formatG(value: Float): String = String.format(Locale.GERMAN, "%.2f", value)

    fun formatSpeed(speedMs: Float, factor: Float): String =
        String.format(Locale.GERMAN, "%.0f", (speedMs * factor).coerceAtLeast(0f))

    fun formatDistance(meters: Double, factor: Double, unit: String): String =
        String.format(Locale.GERMAN, "%.2f %s", meters * factor, unit)

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(Locale.GERMAN, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.GERMAN, "%02d:%02d", m, s)
        }
    }

    fun formatDateTime(ms: Long): String = if (ms <= 0L) "Noch nie" else dateFmt.format(Date(ms))
}
