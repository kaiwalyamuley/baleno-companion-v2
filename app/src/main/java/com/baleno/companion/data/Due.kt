package com.baleno.companion.data

import com.baleno.companion.util.Fmt

private const val DAY_MS = 86_400_000L

enum class DueLevel(val rank: Int) { OVERDUE(0), SOON(1), OK(2), UNKNOWN(3) }

data class DueInfo(val level: DueLevel, val kmLeft: Double?, val daysLeft: Long?) {
    val text: String
        get() {
            if (level == DueLevel.UNKNOWN) return "Not set yet. Tap Mark done after the next service."
            val parts = mutableListOf<String>()
            kmLeft?.let { parts += if (it < 0) "${Fmt.kmValue(-it)} overdue" else "due in ${Fmt.kmValue(it)}" }
            daysLeft?.let { parts += if (it < 0) "${-it} days overdue" else "due in $it days" }
            return parts.joinToString(" · ")
        }
}

fun MaintenanceItem.due(odoKm: Double, now: Long): DueInfo {
    val kmLeft = if (intervalKm != null && lastDoneKm != null) lastDoneKm + intervalKm - odoKm else null
    val daysLeft = if (intervalDays != null && lastDoneDate != null) {
        (lastDoneDate + intervalDays * DAY_MS - now) / DAY_MS
    } else null
    if (kmLeft == null && daysLeft == null) return DueInfo(DueLevel.UNKNOWN, null, null)
    val level = when {
        (kmLeft ?: 1.0) < 0 || (daysLeft ?: 1L) < 0 -> DueLevel.OVERDUE
        (kmLeft ?: Double.MAX_VALUE) < 500 || (daysLeft ?: Long.MAX_VALUE) < 15 -> DueLevel.SOON
        else -> DueLevel.OK
    }
    return DueInfo(level, kmLeft, daysLeft)
}

fun MaintenanceItem.intervalText(): String {
    val parts = mutableListOf<String>()
    intervalKm?.let { parts += Fmt.kmValue(it.toDouble()) }
    intervalDays?.let { d ->
        parts += when {
            d % 365 == 0 -> if (d == 365) "1 year" else "${d / 365} years"
            d % 30 == 0 -> "${d / 30} months"
            else -> "$d days"
        }
    }
    return if (parts.isEmpty()) "No interval" else "Every " + parts.joinToString(" or ")
}
