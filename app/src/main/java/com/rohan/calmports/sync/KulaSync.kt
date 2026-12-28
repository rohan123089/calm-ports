package com.rohan.calmports.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.rohan.calmports.sync.engine.CardSync
import com.rohan.calmports.sync.engine.CloudClient
import com.rohan.calmports.vault.Vault
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.concurrent.thread

/**
 * Keeps Inbox, To-do, Keep and To read the same as the laptop, through Kula's online copy. Everything is sealed on the phone first.
 * Satchel is not needed; if it syncs the same folder too, both arrive at the same files.
 */
object KulaSync {
    data class Status(val paired: Boolean, val lastOk: Long, val error: String)

    private const val PREFS = "calm_sync"
    private const val SOON_MS = 700L
    private val lane = Executors.newSingleThreadScheduledExecutor()
    private var pending: ScheduledFuture<*>? = null
    private val round = Any()
    @Volatile private var code: PairCode? = null

    /** Set by the open screen: files here changed. Called off the main thread. */
    @Volatile var onArrived: (() -> Unit)? = null

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called when the app starts: a restart of the phone forgets the background round. */
    fun start(ctx: Context) { if (paired(ctx)) SyncJob.schedule(ctx.applicationContext) }

    fun paired(ctx: Context) = prefs(ctx).contains("code")
    fun status(ctx: Context) = prefs(ctx).let { Status(it.contains("code"), it.getLong("ok", 0), it.getString("error", "").orEmpty()) }

    /** Checks the code against the online copy before keeping it. Returns "" or what went wrong. Not for the main thread. */
    fun pair(ctx: Context, text: String): String = synchronized(round) {
        val c = try { PairCode.parse(text) } catch (e: IllegalArgumentException) { return e.message.orEmpty() }
        runCatching { CloudClient(c.url, c.token).status() }.onFailure {
            return if ("401" in it.message.orEmpty() || "403" in it.message.orEmpty()) "The online copy didn't accept this code. Show a new one in Kula." else "Couldn't reach the online copy. Check your internet and try again."
        }
        val sealed = runCatching { Locked.seal(text) }.getOrNull() ?: return "This phone couldn't lock the code away safely, so it wasn't kept."
        // A new pairing starts clean: what was known about another online copy would read as deletions.
        prefs(ctx).edit().clear().putString("code", sealed).commit()
        code = c
        SyncJob.schedule(ctx)
        ""
    }

    /** Stops syncing. Every file stays where it is. */
    fun unpair(ctx: Context) = synchronized(round) {
        prefs(ctx).edit().clear().commit()
        code = null
        SyncJob.cancel(ctx)
    }

    /** This phone's own name in the online copy. Kept when connecting again, so it doesn't use up another of the eight places. */
    private fun deviceId(ctx: Context): String = ctx.applicationContext.getSharedPreferences("calm_sync_device", Context.MODE_PRIVATE).let { p ->
        p.getString("id", null) ?: UUID.randomUUID().toString().also { p.edit().putString("id", it).commit() }
    }

    /** Sync shortly. Many calls in a row make one round. */
    @Synchronized
    fun soon(ctx: Context, delayMs: Long = SOON_MS) {
        val app = ctx.applicationContext
        if (!paired(app)) return
        pending?.cancel(false)
        pending = lane.schedule({ if (runOnce(app)) onArrived?.invoke() }, delayMs, TimeUnit.MILLISECONDS)
    }

    /** One round. True when files on this phone changed. */
    fun runOnce(ctx: Context): Boolean = synchronized(round) {
        val app = ctx.applicationContext
        val p = prefs(app)
        val sealed = p.getString("code", null) ?: return false
        val vault = Vault(app)
        val folder = vault.folderId() ?: return false
        val c = code ?: runCatching { PairCode.parse(Locked.open(sealed)) }.getOrNull()?.also { code = it }
        if (c == null) { p.edit().putString("error", "The saved code can't be opened any more. Connect again.").apply(); return false }
        // Another folder starts clean: what was in the old one must not count as deleted.
        val known = p.getString("state", null).takeIf { p.getString("folder", null) == folder }
        val state = if (known == null) CardSync.State(uuid = deviceId(app)) else CardSync.State.fromJson(known).also { it.uuid = deviceId(app) }
        try {
            val client = CloudClient(c.url, c.token)
            val r = CardSync.run(VaultFiles(vault), Online(client), c.filesKey, state)
            p.edit().putString("state", state.toJson()).putString("folder", folder).putLong("ok", System.currentTimeMillis()).remove("error").apply()
            r.downloaded + r.removed + r.merged + r.conflicts > 0
        } catch (e: Exception) {
            // What was learned stays, even when the round stopped halfway.
            p.edit().putString("state", state.toJson()).putString("folder", folder).putString("error", problem(e)).apply()
            false
        }
    }

    private fun problem(e: Exception) = when {
        e is SecurityException -> "Calm ports can't open your Kula folder any more. Choose it again in Setup."
        e is java.io.IOException -> "No connection just now. It will try again."
        "401" in e.message.orEmpty() || "403" in e.message.orEmpty() -> "The online copy no longer accepts this phone. Connect again."
        "->" in e.message.orEmpty() -> "The online copy had a problem just now. It will try again."
        else -> e.message.orEmpty().ifEmpty { "Sync stopped. It will try again." }
    }

    private class Online(private val c: CloudClient) : CardSync.Blobs {
        override fun put(id: String, bytes: ByteArray) = c.putBlob(id, bytes)
        override fun getOrNull(id: String) = c.getBlobOrNull(id)
    }

    private class VaultFiles(private val vault: Vault) : CardSync.Files {
        // The engine always reads a file just before replacing or deleting it. If you edit it in between, it is left for the next round.
        private var last: Pair<String, ByteArray?>? = null
        private fun seen(rel: String) = last?.takeIf { it.first == rel }?.second

        override fun scan() = vault.syncScan(CardSync.ROOTS)
        override fun read(rel: String) = vault.syncRead(rel).also { last = rel to it }
        override fun write(rel: String, bytes: ByteArray, mtime: Long) = vault.syncWrite(rel, bytes, seen(rel))
        override fun delete(rel: String) = seen(rel)?.let { vault.syncDelete(rel, it) } ?: false
        override fun stash(sub: String, rel: String, bytes: ByteArray, now: Long) {
            val stamp = java.time.Instant.ofEpochMilli(now).toString().replace(":", "-").replace(".", "-")
            check(vault.syncWrite("_Quarantine/$sub/${stamp}__${rel.replace("/", "__")}", bytes, null) != null) { "Couldn't keep a copy of a changed note, so it was left alone." }
        }
    }
}

/** The pairing code, locked with a key that never leaves this phone's secure storage. */
private object Locked {
    private const val ALIAS = "calm_ports_sync"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
            )
        }.generateKey()
    }

    fun seal(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.doFinal(text.toByteArray(Charsets.UTF_8))
        return JSONObject().put("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP)).put("d", Base64.encodeToString(out, Base64.NO_WRAP)).toString()
    }

    fun open(sealed: String): String {
        val j = JSONObject(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(j.getString("iv"), Base64.NO_WRAP))) }
        return String(c.doFinal(Base64.decode(j.getString("d"), Base64.NO_WRAP)), Charsets.UTF_8)
    }
}

/** Syncs every 15 minutes or so while Calm ports is not on screen, whenever there is internet. */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "kula-sync") {
            runCatching { if (KulaSync.runOnce(applicationContext)) KulaSync.onArrived?.invoke() }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 4102
        private fun scheduler(ctx: Context) = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler

        fun schedule(ctx: Context) {
            runCatching {
                val jobs = scheduler(ctx) ?: return
                if (jobs.getPendingJob(ID) != null) return
                jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(ctx, SyncJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPeriodic(15 * 60_000L).build(),
                )
            }
        }

        fun cancel(ctx: Context) { runCatching { scheduler(ctx)?.cancel(ID) } }
    }
}
