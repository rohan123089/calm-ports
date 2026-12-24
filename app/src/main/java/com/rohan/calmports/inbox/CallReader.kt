package com.rohan.calmports.inbox

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/** Reads missed calls from the call log (runtime READ_CALL_LOG). Names or numbers only. */
object CallReader {
    const val PERMISSION = Manifest.permission.READ_CALL_LOG
    private const val DAYS = 3L
    private const val MAX_ROWS = 500

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun dialerPackage(context: Context): String =
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
            ?: "com.google.android.dialer"

    fun missed(context: Context, now: Long = System.currentTimeMillis()): List<InboxItem> {
        if (!hasPermission(context)) return emptyList()
        val since = now - DAYS * 24 * 60 * 60 * 1000
        val rows = ArrayList<CallRow>()
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.NUMBER_PRESENTATION),
                "${CallLog.Calls.DATE} >= ?",
                arrayOf(since.toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && rows.size < MAX_ROWS) {
                    val missed = when (c.getInt(3)) {
                        CallLog.Calls.MISSED_TYPE -> true
                        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.OUTGOING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> false
                        else -> continue
                    }
                    val hidden = c.getInt(4) != CallLog.Calls.PRESENTATION_ALLOWED
                    rows.add(CallRow(if (hidden) null else c.getString(0), if (hidden) InboxLogic.PRIVATE else c.getString(1), c.getLong(2), missed))
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return InboxLogic.callItems(InboxLogic.stillMissed(rows), dialerPackage(context))
    }
}
