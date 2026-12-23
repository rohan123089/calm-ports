package com.rohan.calmports.home

import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Direct shortcuts into Android's own Settings screens (no extra permissions needed). */
object SystemSettingsSearch {
    data class Item(
        val id: String,
        val title: String,
        val detail: String,
        val keywords: String,
        val action: String,
    )

    val items: List<Item> = listOf(
        Item("sys:wifi", "Wi-Fi", "Wireless networks", "wifi internet network wireless hotspot", Settings.ACTION_WIFI_SETTINGS),
        Item("sys:bluetooth", "Bluetooth", "Paired devices", "bluetooth bt headphones earbuds speaker", Settings.ACTION_BLUETOOTH_SETTINGS),
        Item("sys:airplane", "Airplane mode", "Network & internet", "airplane flight offline cellular mobile data", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        Item("sys:data", "Mobile network", "SIM & cellular data", "cellular sim 5g lte mobile data roaming", Settings.ACTION_DATA_ROAMING_SETTINGS),
        Item("sys:display", "Display", "Brightness, dark theme, timeout", "display brightness dark mode night light screen timeout font", Settings.ACTION_DISPLAY_SETTINGS),
        Item("sys:sound", "Sound & vibration", "Volume, ringtone, DND", "sound volume ringtone vibrate alarm media mute", Settings.ACTION_SOUND_SETTINGS),
        Item("sys:notifications", "Notifications", "App alerts & Do Not Disturb", "notifications alerts badge dnd do not disturb", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS),
        Item("sys:battery", "Battery", "Usage & saver", "battery power charging saver usage", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        Item("sys:storage", "Storage", "Space & cached files", "storage space disk memory files", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        Item("sys:apps", "Installed apps", "Manage apps & permissions", "apps uninstall permissions default force stop", Settings.ACTION_APPLICATION_SETTINGS),
        Item("sys:accessibility", "Accessibility", "Calm ports service & display aids", "accessibility calm ports service talkback caption", Settings.ACTION_ACCESSIBILITY_SETTINGS),
        Item("sys:location", "Location", "GPS & app location access", "location gps maps privacy", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        Item("sys:privacy", "Privacy", "Permissions & controls", "privacy permissions camera mic microphone", Settings.ACTION_PRIVACY_SETTINGS),
        Item("sys:security", "Security", "Lock screen & updates", "security lock fingerprint pin password", Settings.ACTION_SECURITY_SETTINGS),
        Item("sys:date", "Date & time", "Time zone & 24-hour clock", "date time clock timezone 24h", Settings.ACTION_DATE_SETTINGS),
        Item("sys:home", "Default home app", "Switch launcher", "launcher default home pixel", Settings.ACTION_HOME_SETTINGS),
    )

    private val byId = items.associateBy { it.id }

    fun entries(): List<SearchEntry> = items.map {
        SearchEntry(it.id, SearchKind.SystemSetting, it.title, it.detail, keywords = it.keywords)
    }

    fun open(ctx: Context, id: String): Boolean {
        val item = byId[id] ?: return false
        val primary = Intent(item.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(primary) }.isSuccess) return true
        return runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
