package com.rohan.calmports.apps

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import com.rohan.calmports.ports.PortedApp

/** How an app can leave the phone while staying in the drawer. */
enum class Removal {
    /** Android keeps its data, and gets the app back itself. */
    Archive,
    /** Android cannot archive it, so its data goes too. */
    Delete,
    /** Part of the phone. */
    None,
}

/** Removing apps, and getting them back. Android asks before it does either. */
object AppArchive {
    private const val PREFS = "calm_home"
    private const val KEY = "kept_apps"
    private const val ACTION_STATUS = "com.rohan.calmports.ARCHIVE_STATUS"
    private const val EXTRA_PACKAGE = "calm.package"
    private const val EXTRA_RESTORE = "calm.restore"
    private const val PLAY = "com.android.vending"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun stored(context: Context) = KeptApps.deserialize(prefs(context).getString(KEY, null))
    private fun save(context: Context, kept: List<KeptApp>) = prefs(context).edit().putString(KEY, KeptApps.serialize(kept)).apply()

    /** Archived and deleted-but-kept apps, by name. */
    fun shelf(context: Context, installed: Set<String>): List<PortedApp> {
        val before = stored(context)
        val now = KeptApps.reconcile(before, installed, archivedByAndroid(context))
        if (now.kept != before) save(context, now.kept)
        return now.shelf
    }

    private fun archivedByAndroid(context: Context): List<PortedApp> {
        if (Build.VERSION.SDK_INT < 35) return emptyList()
        return runCatching {
            context.getSystemService(LauncherApps::class.java)
                .getActivityList(null, Process.myUserHandle())
                .filter { it.activityInfo.isArchived || it.applicationInfo.isArchived }
                .map { PortedApp(it.applicationInfo.packageName, it.label.toString(), it.applicationInfo.packageName) }
                .distinctBy { it.packageName }
        }.getOrDefault(emptyList())
    }

    fun removal(context: Context, packageName: String): Removal {
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull() ?: return Removal.None
        if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) return Removal.None
        val can = Build.VERSION.SDK_INT >= 35 && runCatching { pm.isAppArchivable(packageName) }.getOrDefault(false)
        return if (can) Removal.Archive else Removal.Delete
    }

    /** Starts removing [app]. False if Android would not even ask. */
    fun remove(context: Context, app: PortedApp): Boolean {
        val how = removal(context, app.packageName)
        if (how == Removal.None) return false
        val before = stored(context)
        save(context, KeptApps.keep(before, app))
        val asked = runCatching {
            if (how == Removal.Archive && Build.VERSION.SDK_INT >= 35) {
                context.packageManager.packageInstaller.requestArchive(app.packageName, status(context, app.packageName, restore = false))
            } else {
                context.startActivity(uninstall(app.packageName))
            }
        }.isSuccess
        if (!asked) save(context, before)
        return asked
    }

    /** Gets [app] back: Android restores an archived one, otherwise its Play Store page opens. */
    fun restore(context: Context, app: PortedApp): Restore {
        if (Build.VERSION.SDK_INT >= 35 && archivedByAndroid(context).any { it.packageName == app.packageName }) {
            val asked = runCatching {
                context.packageManager.packageInstaller.requestUnarchive(app.packageName, status(context, app.packageName, restore = true))
            }.isSuccess
            if (asked) return Restore.Asked
        }
        return if (openStore(context, app.packageName)) Restore.Store else Restore.Failed
    }

    enum class Restore { Asked, Store, Failed }

    /** Takes [app] off the shelf. One Android still holds the data of has to be deleted for that, and Android asks. */
    fun forget(context: Context, app: PortedApp) {
        save(context, KeptApps.forget(stored(context), app.packageName))
        if (archivedByAndroid(context).any { it.packageName == app.packageName }) {
            runCatching { context.startActivity(uninstall(app.packageName)) }
        }
    }

    fun openStore(context: Context, packageName: String): Boolean {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
        return runCatching { context.startActivity(Intent(page).setPackage(PLAY)) }.isSuccess ||
            runCatching { context.startActivity(page) }.isSuccess
    }

    private fun uninstall(packageName: String) = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))

    /** Android fills in the answer, so this has to be changeable; it can only come back to this app. */
    private fun status(context: Context, packageName: String, restore: Boolean) = PendingIntent.getBroadcast(
        context,
        packageName.hashCode() * 2 + (if (restore) 1 else 0),
        Intent(ACTION_STATUS).setPackage(context.packageName).putExtra(EXTRA_PACKAGE, packageName).putExtra(EXTRA_RESTORE, restore),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    ).intentSender

    /**
     * Listens while a screen is open: [changed] when apps come or go, [failed] when Android could not do what was
     * asked (or you said no). Returns how to stop listening.
     */
    fun watch(context: Context, changed: () -> Unit, failed: (packageName: String, restoring: Boolean, cancelled: Boolean) -> Unit): () -> Unit {
        val packages = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = changed()
        }
        val answers = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return
                val restoring = intent.getBooleanExtra(EXTRA_RESTORE, false)
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (ask != null) {
                    if (runCatching { context.startActivity(ask) }.isFailure) failed(pkg, restoring, false)
                    return
                }
                val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
                val unarchive = if (restoring && Build.VERSION.SDK_INT >= 35) intent.getIntExtra(PackageInstaller.EXTRA_UNARCHIVE_STATUS, 0) else 0
                if (code != PackageInstaller.STATUS_SUCCESS || unarchive != 0) {
                    failed(pkg, restoring, code == PackageInstaller.STATUS_FAILURE_ABORTED)
                }
                changed()
            }
        }
        val events = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, packages, events, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(context, answers, IntentFilter(ACTION_STATUS), ContextCompat.RECEIVER_NOT_EXPORTED)
        return {
            runCatching { context.unregisterReceiver(packages) }
            runCatching { context.unregisterReceiver(answers) }
        }
    }
}
