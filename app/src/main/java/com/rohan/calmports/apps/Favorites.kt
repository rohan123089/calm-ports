package com.rohan.calmports.apps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager

/** The few apps listed on Home, in order. Separate from which apps open calmly. */
object Favorites {
    const val MAX = 6
    private const val PREFS = "calm_home"
    private const val KEY = "favorites"

    /** Stored list, or null before anything was ever chosen. */
    fun stored(context: Context): List<String>? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.split('\n')?.filter { it.isNotEmpty() }

    fun save(context: Context, packages: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, packages.distinct().take(MAX).joinToString("\n")).apply()
    }

    /** First run: phone, messages, the suggested apps, then camera. */
    fun seed(phone: String?, sms: String?, suggested: List<String>, camera: String?, installed: Set<String>): List<String> {
        val ends = listOfNotNull(phone, sms).distinct().filter { it in installed }
        val cam = camera?.takeIf { it in installed }
        val room = MAX - ends.size - (if (cam != null) 1 else 0)
        val middle = suggested.filter { it in installed && it !in ends && it != cam }.take(room)
        return (ends + middle + listOfNotNull(cam)).distinct()
    }

    fun list(context: Context, installed: Set<String>, suggested: List<String>): List<String> {
        stored(context)?.let { return it.filter { p -> p in installed } }
        val pm = context.packageManager
        val phone = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val camera = pm.resolveActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), 0)?.activityInfo?.packageName
        return seed(phone, sms, suggested, camera, installed).also { save(context, it) }
    }

    fun toggle(current: List<String>, packageName: String): List<String> =
        if (packageName in current) current - packageName else (current + packageName).take(MAX)

    fun move(current: List<String>, packageName: String, by: Int): List<String> {
        val i = current.indexOf(packageName)
        val j = i + by
        if (i < 0 || j !in current.indices) return current
        return current.toMutableList().also { it[i] = it[j]; it[j] = packageName }
    }
}
