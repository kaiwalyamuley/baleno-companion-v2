package com.baleno.phonelink

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import org.json.JSONObject

/** Phone-side lookups for the car: contacts (for "call Mom") and the next calendar event. */
object PhoneData {

    private fun granted(ctx: Context, perm: String) =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    /** Best match for a spoken name: exact, then starts-with, then contains. (display name, number) */
    fun findContact(ctx: Context, spoken: String): Pair<String, String>? {
        val q = spoken.trim()
        if (q.isBlank() || !granted(ctx, Manifest.permission.READ_CONTACTS)) return null
        val found = mutableListOf<Pair<String, String>>()
        runCatching {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$q%"),
                null,
            )?.use { c ->
                while (c.moveToNext() && found.size < 50) {
                    val name = c.getString(0) ?: continue
                    val number = c.getString(1) ?: continue
                    found += name to number
                }
            }
        }
        return found.firstOrNull { it.first.equals(q, true) }
            ?: found.firstOrNull { it.first.startsWith(q, true) }
            ?: found.firstOrNull()
    }

    /** The next timed event in the coming 24 hours, as a message for the car. */
    fun nextEvent(ctx: Context): JSONObject? {
        if (!granted(ctx, Manifest.permission.READ_CALENDAR)) return null
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, now + 24 * 3_600_000L)
        }.build()
        return runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.ALL_DAY),
                null, null, "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(3) == 1) continue
                    val begin = c.getLong(1)
                    if (begin < now - 10 * 60_000L) continue
                    return@use JSONObject().put("t", "event").put("title", c.getString(0) ?: "Event").put("start", begin).put("where", c.getString(2) ?: "")
                }
                JSONObject().put("t", "event")   // no event: clears the car's widget
            }
        }.getOrNull()
    }
}
