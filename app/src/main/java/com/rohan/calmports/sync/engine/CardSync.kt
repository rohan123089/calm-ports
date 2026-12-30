// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../cloud/CardSync.kt) so Calm ports syncs exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork it.
package com.rohan.calmports.sync.engine

import org.json.JSONObject
import java.util.UUID

/**
 * Card sync over the online copy: keeps Keep/, Inbox/, Todo/ and Read/ the same on every paired device, whether or not
 * Syncthing is up. Exactly the algorithm of electron/cloudVault/cardSync.cjs (read its header for the idea):
 * one sealed ledger blob per device slot, one sealed blob per file named from its sha, a per-file "mine" (what this
 * device last published or placed) and "seen" (what it last dealt with from the others) to tell who changed what.
 */
object CardSync {
    const val SLOTS = 8
    val ROOTS = listOf("Keep", "Inbox", "Todo", "Read")
    private const val HIST_MAX = 12
    private const val THIN_MS = 10L * 60 * 1000
    const val MAX_BYTES = 3 * 1024 * 1024
    private val EXT = Regex("\\.(md|png|jpe?g|webp|gif)$", RegexOption.IGNORE_CASE)
    private val SKIP = Regex("\\.sync-conflict-|\\.kula-sync-|\\.tmp$", RegexOption.IGNORE_CASE)
    private const val TOMBSTONE_MS = 30L * 24 * 3600 * 1000
    private val SALT = "kula-cardsync/v1".toByteArray(Charsets.UTF_8)

    fun inScope(rel: String): Boolean {
        val parts = rel.split("/")
        if (parts.size < 2 || parts[0] !in ROOTS || !EXT.containsMatchIn(rel)) return false
        if (parts.any { it.startsWith(".") || it.startsWith("~") }) return false
        return !SKIP.containsMatchIn(rel)
    }

    private fun hex32(filesKey: ByteArray, label: String): String =
        Seal.hmacSha256(filesKey, label.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(32)

    fun ledgerId(filesKey: ByteArray, slot: Int) = hex32(filesKey, "cardsync-ledger:$slot")
    fun fileId(filesKey: ByteArray, sha: String) = hex32(filesKey, "cardsync-file:$sha")
    fun fileKey(filesKey: ByteArray, id: String): ByteArray =
        Seal.hkdfSha256(filesKey, SALT, id.toByteArray(Charsets.UTF_8), 32)

    data class Entry(val sha: String, val mtime: Long, val size: Long = 0, val gone: Boolean = false, val hist: List<String>? = null)
    data class Conflict(val rel: String, val remoteWins: Boolean)
    data class Plan(
        val download: List<String>,
        val conflict: List<Conflict>,
        val dropLocal: List<String>,
        val settle: Map<String, String>,
    )

    /** Same decision table as plan() in cardSync.cjs. */
    fun plan(local: Map<String, Entry>, mine: Map<String, String>, seen: Map<String, String>, remote: Map<String, Entry>): Plan {
        val download = mutableListOf<String>()
        val conflict = mutableListOf<Conflict>()
        val drop = mutableListOf<String>()
        val settle = linkedMapOf<String, String>()
        for (rel in remote.keys.sorted()) {
            val l = local[rel]
            val r = remote.getValue(rel)
            // Did they know about our version when they made theirs? (No hist: an older app, assume yes.)
            val knewOurs = l == null || r.hist == null || l.sha == seen[rel] || l.sha == r.sha || l.sha in r.hist
            if (r.gone) {
                if (l != null && l.sha == mine[rel] && knewOurs) drop += rel
                continue
            }
            if (l != null && l.sha == r.sha) { settle[rel] = r.sha; continue }
            if (seen[rel] == r.sha) continue
            if (l == null || (l.sha == mine[rel] && knewOurs)) { download += rel; continue }
            val remoteWins = r.mtime > l.mtime || (r.mtime == l.mtime && r.sha > l.sha)
            conflict += Conflict(rel, remoteWins)
        }
        return Plan(download, conflict, drop, settle)
    }

    fun mergeRemote(ledgers: List<Map<String, Entry>>): Map<String, Entry> {
        val merged = linkedMapOf<String, Entry>()
        for (led in ledgers) for ((rel, e) in led) {
            val cur = merged[rel]
            if (cur == null || e.mtime > cur.mtime || (e.mtime == cur.mtime && !e.gone && cur.gone)) merged[rel] = e
        }
        return merged
    }

    /** Where files live on this device. The app implements it over its vault folder; tests over a map. */
    interface Files {
        fun scan(): List<Found>
        fun read(rel: String): ByteArray?
        /** Writes (create or replace) and returns the file's mtime and size afterwards, or null if it could not. */
        fun write(rel: String, bytes: ByteArray, mtime: Long): Found?
        fun delete(rel: String): Boolean
        /** Keeps a copy under _Quarantine/<sub>/ so nothing is ever lost. */
        fun stash(sub: String, rel: String, bytes: ByteArray, now: Long)
    }
    data class Found(val rel: String, val mtime: Long, val size: Long)

    interface Blobs {
        fun put(id: String, bytes: ByteArray)
        fun getOrNull(id: String): ByteArray?
    }

    /** Kept between rounds. toJson/fromJson store it on the phone. */
    class State(
        var uuid: String = UUID.randomUUID().toString(),
        var slot: Int = -1,
        val mine: MutableMap<String, String> = linkedMapOf(),
        val seen: MutableMap<String, String> = linkedMapOf(),
        var ledger: Map<String, Entry> = emptyMap(),
        val uploaded: MutableSet<String> = linkedSetOf(),
        val shaCache: MutableMap<String, Triple<String, Long, Long>> = linkedMapOf(),
        var thinSince: Long = 0,
    ) {
        fun toJson(): String {
            val o = JSONObject()
            o.put("uuid", uuid).put("slot", slot).put("thinSince", thinSince)
            o.put("mine", JSONObject(mine as Map<*, *>)).put("seen", JSONObject(seen as Map<*, *>))
            o.put("ledger", filesJson(ledger))
            o.put("uploaded", org.json.JSONArray(uploaded.toList()))
            val sc = JSONObject()
            for ((k, v) in shaCache) sc.put(k, JSONObject().put("sha", v.first).put("mtime", v.second).put("size", v.third))
            o.put("shaCache", sc)
            return o.toString()
        }
        companion object {
            fun fromJson(text: String?): State {
                if (text.isNullOrBlank()) return State()
                return runCatching {
                    val o = JSONObject(text)
                    val s = State(uuid = o.getString("uuid"), slot = o.optInt("slot", -1), thinSince = o.optLong("thinSince", 0))
                    o.optJSONObject("mine")?.let { m -> m.keys().forEach { s.mine[it] = m.getString(it) } }
                    o.optJSONObject("seen")?.let { m -> m.keys().forEach { s.seen[it] = m.getString(it) } }
                    s.ledger = parseFiles(o.optJSONObject("ledger"))
                    o.optJSONArray("uploaded")?.let { a -> for (i in 0 until a.length()) s.uploaded += a.getString(i) }
                    o.optJSONObject("shaCache")?.let { m ->
                        m.keys().forEach { k -> val e = m.getJSONObject(k); s.shaCache[k] = Triple(e.getString("sha"), e.getLong("mtime"), e.getLong("size")) }
                    }
                    s
                }.getOrElse { State() }
            }
        }
    }

    data class Result(
        val uploaded: Int = 0,
        val downloaded: Int = 0,
        val conflicts: Int = 0,
        val removed: Int = 0,
        val merged: Int = 0,
        /** Our ledger changed, so the other devices have something to fetch. */
        val published: Boolean = false,
        /** Paths whose text is new here (ours or theirs), and paths that went away: what the searchable copy needs. */
        val changed: List<String> = emptyList(),
        val gone: List<String> = emptyList(),
        /** Folders the laptop lets Claude read. Empty until the laptop has said so. */
        val readable: Set<String> = emptySet(),
    )

    /** Newest first, no repeats, capped. Same as joinHist() in cardSync.cjs. */
    private fun joinHist(cur: String, vararg lists: List<String?>): List<String> =
        lists.asList().flatten().filterNotNull().filter { it.isNotEmpty() && it != cur }.distinct().take(HIST_MAX)

    private fun filesJson(files: Map<String, Entry>): JSONObject {
        val o = JSONObject()
        for ((rel, e) in files) {
            val j = JSONObject().put("sha", e.sha).put("mtime", e.mtime)
            if (e.gone) j.put("gone", true) else j.put("size", e.size)
            if (e.hist != null) j.put("hist", org.json.JSONArray(e.hist))
            o.put(rel, j)
        }
        return o
    }

    private fun parseFiles(o: JSONObject?): Map<String, Entry> {
        val out = linkedMapOf<String, Entry>()
        if (o == null) return out
        for (rel in o.keys()) {
            val e = o.getJSONObject(rel)
            out[rel] = Entry(e.getString("sha"), e.getLong("mtime"), e.optLong("size", 0), e.optBoolean("gone", false),
                e.optJSONArray("hist")?.let { a -> (0 until a.length()).map { a.getString(it) } })
        }
        return out
    }

    private class Ledger(val uuid: String, val files: Map<String, Entry>, val updated: Long, val readable: Set<String>?)

    private fun fetchLedger(blobs: Blobs, filesKey: ByteArray, slot: Int): Ledger? {
        val buf = blobs.getOrNull(ledgerId(filesKey, slot)) ?: return null
        val j = JSONObject(String(Seal.open(filesKey, buf, "cardsync-ledger:$slot"), Charsets.UTF_8))
        val open = j.optJSONArray("readable")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
        return Ledger(j.optString("uuid"), parseFiles(j.optJSONObject("files")), j.optLong("updated", 0), open)
    }

    private fun claimSlot(blobs: Blobs, filesKey: ByteArray, st: State): Int {
        if (st.slot >= 0) {
            val mine = runCatching { fetchLedger(blobs, filesKey, st.slot) }.getOrNull()
            if (mine == null || mine.uuid == st.uuid) return st.slot
            st.slot = -1
        }
        val start = (Seal.sha256Hex(st.uuid.toByteArray(Charsets.UTF_8)).take(8).toLong(16) % SLOTS).toInt()
        for (i in 0 until SLOTS) {
            val slot = (start + i) % SLOTS
            val led = fetchLedger(blobs, filesKey, slot)
            if (led == null || led.uuid == st.uuid) { st.slot = slot; return slot }
        }
        throw IllegalStateException("Eight devices already use this online copy.")
    }

    /** One round. Changes `st` in place; the caller saves it afterwards. */
    fun run(files: Files, blobs: Blobs, filesKey: ByteArray, st: State, now: Long = System.currentTimeMillis()): Result {
        var uploaded = 0; var downloaded = 0; var conflicts = 0; var removed = 0; var merged = 0; var published = false
        val changed = linkedSetOf<String>(); val goneNow = linkedSetOf<String>()
        val slot = claimSlot(blobs, filesKey, st)

        val others = mutableListOf<Ledger>()
        for (s in 0 until SLOTS) {
            if (s == slot) continue
            runCatching { fetchLedger(blobs, filesKey, s) }.getOrNull()?.let { others += it }
        }
        val remote = mergeRemote(others.map { it.files })
        val readable = others.filter { it.readable != null }.maxByOrNull { it.updated }?.readable.orEmpty()

        // what is here
        val found = files.scan().filter { inScope(it.rel) && it.size <= MAX_BYTES }.associateBy { it.rel }
        // Most cards gone at once usually means the folder is gone (or its permission), not that someone deleted everything.
        val had = st.ledger.values.count { !it.gone }
        if (had >= 10 && found.size < had * 0.5) {
            if (st.thinSince == 0L) st.thinSince = now
            check(found.isNotEmpty() && now - st.thinSince >= THIN_MS) {
                "Stopping: ${had - found.size} of $had cards are missing from this device. Check that the vault folder is still there."
            }
        } else st.thinSince = 0
        val local = linkedMapOf<String, Entry>()
        for ((rel, f) in found) {
            val c = st.shaCache[rel]
            val sha = if (c != null && c.second == f.mtime && c.third == f.size) c.first
            else Seal.sha256Hex(files.read(rel) ?: continue)
            st.shaCache[rel] = Triple(sha, f.mtime, f.size)
            local[rel] = Entry(sha, f.mtime, f.size)
        }
        st.shaCache.keys.retainAll(found.keys)

        // They hold exactly what we published and we have since deleted it: nothing new from them, so our delete stands.
        for ((rel, r) in remote) if (rel !in local && !r.gone && r.sha == st.mine[rel]) st.seen[rel] = r.sha
        val p = plan(local, st.mine, st.seen, remote)

        fun fetchSha(want: String): ByteArray? {
            val id = fileId(filesKey, want)
            val sealed = blobs.getOrNull(id) ?: return null
            val buf = Seal.open(fileKey(filesKey, id), sealed, id)
            return if (Seal.sha256Hex(buf) == want) buf else null
        }
        fun fetch(rel: String) = fetchSha(remote.getValue(rel).sha)
        val history = HashMap<String, List<String>>() // rel -> versions the file now on disk replaces
        val stampOf = HashMap<String, Long>() // rel -> the time to publish for a file that came from the others
        /** Changed since we hashed it? Then leave it for the next round. */
        fun untouched(rel: String): Boolean {
            val l = local[rel]
            val now2 = files.read(rel)
            return if (l == null) now2 == null else now2 != null && Seal.sha256Hex(now2) == l.sha
        }
        /** Our edit and theirs combined, or null if they touched the same lines. */
        fun combine(rel: String, theirs: ByteArray): String? {
            if (!rel.endsWith(".md", ignoreCase = true)) return null
            val l = local.getValue(rel); val r = remote.getValue(rel)
            val ours = joinHist(l.sha, if (l.sha == st.mine[rel]) emptyList() else listOf(st.mine[rel]), st.ledger[rel]?.hist.orEmpty())
            val baseSha = ours.firstOrNull { it == r.sha || it in r.hist.orEmpty() } ?: return null
            val base = fetchSha(baseSha) ?: return null // a dropped connection ends the round: without the base, one of the two edits would be set aside
            val mineText = String(files.read(rel) ?: return null, Charsets.UTF_8)
            val theirText = String(theirs, Charsets.UTF_8)
            val baseText = String(base, Charsets.UTF_8)
            return if (l.sha < r.sha) Merge3.merge(baseText, mineText, theirText) else Merge3.merge(baseText, theirText, mineText)
        }
        fun place(rel: String, buf: ByteArray, mtime: Long = remote.getValue(rel).mtime): Boolean {
            val after = files.write(rel, buf, mtime) ?: return false
            val sha = Seal.sha256Hex(buf)
            local[rel] = Entry(sha, after.mtime, buf.size.toLong())
            st.shaCache[rel] = Triple(sha, after.mtime, buf.size.toLong())
            st.mine[rel] = sha
            st.seen[rel] = remote.getValue(rel).sha
            return true
        }
        for (rel in p.download) {
            val buf = fetch(rel) ?: continue
            if (!untouched(rel) || !place(rel, buf)) continue
            downloaded++; changed += rel
            val r = remote.getValue(rel)
            history[rel] = joinHist(r.sha, r.hist.orEmpty(), st.ledger[rel]?.hist.orEmpty())
            stampOf[rel] = r.mtime
        }
        for (c in p.conflict) {
            val buf = fetch(c.rel) ?: continue
            if (!untouched(c.rel)) continue
            val l = local.getValue(c.rel); val r = remote.getValue(c.rel)
            val both = joinHist("", listOf(r.sha, l.sha), listOf(st.mine[c.rel]), r.hist.orEmpty(), st.ledger[c.rel]?.hist.orEmpty())
            val text = combine(c.rel, buf)
            if (text != null) {
                val at = maxOf(l.mtime, r.mtime) + 1
                if (!place(c.rel, text.toByteArray(Charsets.UTF_8), at)) continue
                merged++; changed += c.rel
                // Kept even if this round breaks off, so the others learn that this text already holds theirs.
                st.ledger[c.rel]?.let { was -> st.ledger = st.ledger + (c.rel to was.copy(hist = joinHist(was.sha, listOf(r.sha), was.hist.orEmpty()))) }
                history[c.rel] = joinHist(local.getValue(c.rel).sha, both); stampOf[c.rel] = at
                continue
            }
            if (c.remoteWins) {
                files.read(c.rel)?.let { files.stash("sync-conflicts", c.rel, it, now) }
                if (!place(c.rel, buf)) continue
                changed += c.rel; stampOf[c.rel] = r.mtime
                conflicts++; history[c.rel] = joinHist(r.sha, both)
            } else {
                conflicts++; history[c.rel] = joinHist(l.sha, both)
                files.stash("sync-conflicts", c.rel, buf, now)
                st.seen[c.rel] = remote.getValue(c.rel).sha
            }
        }
        for (rel in p.dropLocal) {
            if (!untouched(rel)) continue
            files.read(rel)?.let { files.stash("sync-deleted", rel, it, now) }
            if (files.delete(rel)) {
                local.remove(rel); st.mine.remove(rel); st.shaCache.remove(rel); st.seen[rel] = remote.getValue(rel).sha; removed++; goneNow += rel
            }
        }
        for ((rel, sha) in p.settle) {
            st.mine[rel] = sha; st.seen[rel] = sha
            val old = st.ledger[rel]
            history[rel] = joinHist(sha, if (old?.sha == sha) old.hist.orEmpty() else listOf(old?.sha), remote.getValue(rel).hist.orEmpty())
        }

        // our own ledger
        val prev = st.ledger
        val ledger = linkedMapOf<String, Entry>()
        for ((rel, f) in local) {
            val old = prev[rel]
            val revived = remote[rel]?.gone == true && f.sha != st.mine[rel]
            val kept = old != null && !old.gone && old.sha == f.sha
            var mt = if (revived) maxOf(f.mtime, now) else stampOf[rel] ?: f.mtime
            if (kept && !revived) mt = old!!.mtime
            // A new version must read as newer than the one it replaces, even if the file kept an old date.
            else if (old != null && rel !in stampOf && mt <= old.mtime) mt = maxOf(now, old.mtime + 1)
            val hist = history[rel] ?: if (kept) old!!.hist.orEmpty() else joinHist(f.sha, listOf(old?.sha), old?.hist.orEmpty())
            ledger[rel] = Entry(f.sha, mt, f.size, hist = hist)
            if (!kept) changed += rel
        }
        for ((rel, e) in prev) {
            if (ledger.containsKey(rel)) continue
            if (e.gone) { if (now - e.mtime < TOMBSTONE_MS) ledger[rel] = e }
            else { ledger[rel] = Entry(e.sha, now, 0, gone = true, hist = joinHist("", listOf(e.sha), e.hist.orEmpty())); goneNow += rel }
        }

        // upload what is new, then publish the ledger
        for ((rel, e) in ledger.entries.toList()) {
            if (e.gone || e.sha in st.uploaded) continue
            val buf = files.read(rel)
            if (buf == null || Seal.sha256Hex(buf) != e.sha) { ledger.remove(rel); continue }
            val id = fileId(filesKey, e.sha)
            blobs.put(id, Seal.seal(fileKey(filesKey, id), buf, id))
            st.uploaded += e.sha; uploaded++
        }
        if (ledger != prev) {
            val body = JSONObject().put("uuid", st.uuid).put("updated", now).put("files", filesJson(ledger)).toString()
            blobs.put(ledgerId(filesKey, slot), Seal.seal(filesKey, body.toByteArray(Charsets.UTF_8), "cardsync-ledger:$slot"))
            published = true
        }
        // Only now: a round that broke off before this must not make an offline edit look sent.
        for ((rel, e) in ledger) { if (e.gone) st.mine.remove(rel) else st.mine[rel] = e.sha }
        st.ledger = ledger
        return Result(uploaded, downloaded, conflicts, removed, merged, published, changed.toList(), goneNow.toList(), readable)
    }
}
